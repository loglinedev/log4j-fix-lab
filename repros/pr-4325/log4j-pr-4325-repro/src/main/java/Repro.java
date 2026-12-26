import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractOutputStreamAppender;
import org.apache.logging.log4j.core.appender.OutputStreamManager;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * Shared scenario of the ConsoleAppender buffering family: issues #4262 and #4338, pull requests #4325, #4327, #4341
 * and #4342.
 *
 * <p>{@code System.out} and {@code System.err} are replaced with counting streams before any Log4j class loads. Each
 * case starts one configuration from an XML file, logs a fixed number of fixed-size events, reads the counters while
 * the context is still running (the state at the moment {@code main} would return, before any shutdown), stops the
 * context and reads them again.</p>
 *
 * <p>Usage: {@code java Repro <work directory> <result file> <file that receives fd 1> <file that receives fd 2>}</p>
 */
public final class Repro {

    private static final int EVENTS = 100;
    private static final int EVENT_BYTES = 100;
    private static final long HARD_CAP_MILLIS = 180_000L;

    static final class Counting extends PrintStream {
        private final StringBuilder outsideEvents = new StringBuilder();
        private boolean events;
        private long writes;
        private long bytes;
        private long flushes;
        private long smallest;
        private long largest;

        Counting() {
            super(new OutputStream() {
                @Override
                public void write(final int b) {}

                @Override
                public void write(final byte[] b, final int off, final int len) {}
            });
        }

        synchronized void startEvents() {
            events = true;
            writes = 0;
            bytes = 0;
            flushes = 0;
            smallest = 0;
            largest = 0;
        }

        synchronized void startSetup() {
            events = false;
            outsideEvents.setLength(0);
        }

        synchronized String outsideEvents() {
            return outsideEvents.toString().replace('\n', ' ').replace('|', '/').trim();
        }

        synchronized long[] snapshot() {
            return new long[] {writes, flushes, bytes, smallest, largest};
        }

        private void record(final long length) {
            writes++;
            bytes += length;
            smallest = writes == 1 ? length : Math.min(smallest, length);
            largest = Math.max(largest, length);
        }

        @Override
        public synchronized void write(final int b) {
            if (events) {
                record(1);
            } else if (outsideEvents.length() < 400) {
                outsideEvents.append((char) b);
            }
        }

        @Override
        public synchronized void write(final byte[] buf, final int off, final int len) {
            if (events) {
                record(len);
            } else if (outsideEvents.length() < 400) {
                outsideEvents.append(
                        new String(buf, off, Math.min(len, 400 - outsideEvents.length()), StandardCharsets.UTF_8));
            }
        }

        @Override
        public synchronized void flush() {
            if (events) {
                flushes++;
            }
        }
    }

    private static final Counting OUT = new Counting();
    private static final Counting ERR = new Counting();

    private static File work;
    private static File fd1;
    private static File fd2;
    private static PrintWriter report;
    private static int caseNumber;

    public static void main(final String[] args) throws Exception {
        System.setOut(OUT);
        System.setErr(ERR);
        work = new File(args[0]);
        report = new PrintWriter(new File(args[1]), "UTF-8");
        fd1 = new File(args[2]);
        fd2 = new File(args[3]);
        startWatchdog();
        try {
            run();
            report.println();
            report.println("done");
        } catch (final Throwable t) {
            t.printStackTrace(report);
        } finally {
            report.close();
        }
    }

    private static void run() throws Exception {
        report.println("log4j-core: " + LoggerContext.class.getPackage().getImplementationVersion());
        report.println("java: " + System.getProperty("java.version"));
        report.println("events per case: " + EVENTS + ", " + EVENT_BYTES + " bytes each with pattern %m%n, "
                + (EVENTS * EVENT_BYTES) + " bytes per case");
        report.println("before stop = counters read while the context is running, after the last event;"
                + " after stop = after Configurator.shutdown(context)");
        report.println("direct=true writes to the file descriptor and not to System.out/System.err:"
                + " writes and flushes cannot be counted there, bytes are the growth of the file fd 1 or fd 2 points to");

        report.println();
        report.println("## A. immediateFlush (bufferedIo and bufferSize absent)");
        header();
        for (final String target : new String[] {"SYSTEM_OUT", "SYSTEM_ERR"}) {
            for (final boolean follow : new boolean[] {false, true}) {
                for (final boolean direct : new boolean[] {false, true}) {
                    for (final String immediateFlush : new String[] {null, "true", "false"}) {
                        consoleCase(target, follow, direct, immediateFlush, null, null);
                    }
                }
            }
        }

        report.println();
        report.println("## B. bufferedIo and bufferSize");
        header();
        for (final String target : new String[] {"SYSTEM_OUT", "SYSTEM_ERR"}) {
            for (final boolean[] followDirect : new boolean[][] {{false, false}, {true, false}, {false, true}}) {
                for (final String immediateFlush : new String[] {"true", "false"}) {
                    for (final String bufferedIo : new String[] {"true", "false"}) {
                        for (final String bufferSize : new String[] {"256", null, "16384"}) {
                            consoleCase(
                                    target, followDirect[0], followDirect[1], immediateFlush, bufferedIo, bufferSize);
                        }
                    }
                }
            }
        }

        report.println();
        report.println("## C. two Console appenders on SYSTEM_OUT in one configuration, bufferSize 8192 and 16384");
        twoConsoles();

        report.println();
        report.println("## D. sibling appenders: what the built appender reports for the configured immediateFlush");
        siblings();
    }

    private static void startWatchdog() {
        final Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(HARD_CAP_MILLIS);
            } catch (final InterruptedException e) {
                return;
            }
            report.println("HARD CAP of " + HARD_CAP_MILLIS + " ms reached, halting");
            report.close();
            Runtime.getRuntime().halt(3);
        });
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static void header() {
        report.println("| # | target | follow | direct | immediateFlush | bufferedIo | bufferSize "
                + "| appender.getImmediateFlush() | buffer capacity | manager "
                + "| events | writes before stop | flushes before stop | bytes before stop | write sizes "
                + "| bytes unwritten before stop | writes after stop | flushes after stop | bytes after stop |");
        report.println("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|");
    }

    private static String attribute(final String name, final String value) {
        return value == null ? "" : " " + name + "=\"" + value + "\"";
    }

    private static String shown(final String value) {
        return value == null ? "absent" : value;
    }

    private static File writeConfiguration(final String appenders, final String refs) throws IOException {
        final File file = new File(work, "case-" + caseNumber + ".xml");
        final String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<Configuration name=\"case-" + caseNumber + "\" status=\"ERROR\" shutdownHook=\"disable\">\n"
                + "  <Appenders>\n" + appenders + "  </Appenders>\n"
                + "  <Loggers>\n    <Root level=\"INFO\">\n" + refs + "    </Root>\n  </Loggers>\n"
                + "</Configuration>\n";
        Files.write(file.toPath(), xml.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String message(final int index) {
        final StringBuilder sb = new StringBuilder(String.format("event-%03d ", index));
        while (sb.length() < EVENT_BYTES - System.lineSeparator().length()) {
            sb.append('x');
        }
        return sb.toString();
    }

    private static void consoleCase(
            final String target,
            final boolean follow,
            final boolean direct,
            final String immediateFlush,
            final String bufferedIo,
            final String bufferSize)
            throws IOException {
        caseNumber++;
        final String name = "C" + caseNumber;
        final File configuration = writeConfiguration(
                "    <Console name=\"" + name + "\" target=\"" + target + "\" follow=\"" + follow + "\" direct=\""
                        + direct + "\"" + attribute("immediateFlush", immediateFlush)
                        + attribute("bufferedIo", bufferedIo) + attribute("bufferSize", bufferSize) + ">\n"
                        + "      <PatternLayout pattern=\"%m%n\"/>\n    </Console>\n",
                "      <AppenderRef ref=\"" + name + "\"/>\n");
        final Counting counter = "SYSTEM_OUT".equals(target) ? OUT : ERR;
        final File fd = "SYSTEM_OUT".equals(target) ? fd1 : fd2;
        final String prefix = "| " + caseNumber + " | " + target + " | " + follow + " | " + direct + " | "
                + shown(immediateFlush) + " | " + shown(bufferedIo) + " | " + shown(bufferSize) + " | ";

        OUT.startSetup();
        ERR.startSetup();
        final LoggerContext context = Configurator.initialize("case-" + caseNumber, null, configuration.toURI());
        try {
            final Appender appender = context.getConfiguration().getAppender(name);
            if (!(appender instanceof AbstractOutputStreamAppender)) {
                report.println(prefix + "no appender built: " + ERR.outsideEvents() + " |");
                return;
            }
            final AbstractOutputStreamAppender<?> console = (AbstractOutputStreamAppender<?>) appender;
            final OutputStreamManager manager = console.getManager();
            final Logger logger = context.getLogger("repro");
            final long fdStart = fd.length();
            final long logged = (long) EVENTS * EVENT_BYTES;
            OUT.startEvents();
            ERR.startEvents();
            for (int i = 0; i < EVENTS; i++) {
                logger.info(message(i));
            }
            final long[] before = direct ? null : counter.snapshot();
            final long bytesBefore = direct ? fd.length() - fdStart : before[2];
            Configurator.shutdown(context);
            final long[] after = direct ? null : counter.snapshot();
            final long bytesAfter = direct ? fd.length() - fdStart : after[2];
            report.println(prefix + console.getImmediateFlush() + " | "
                    + manager.getByteBuffer().capacity() + " | " + manager.getName() + " | " + EVENTS + " | "
                    + (direct ? "fd" : String.valueOf(before[0])) + " | "
                    + (direct ? "fd" : String.valueOf(before[1])) + " | " + bytesBefore + " | "
                    + (direct ? "fd" : sizes(before)) + " | " + (logged - bytesBefore) + " | "
                    + (direct ? "fd" : String.valueOf(after[0])) + " | "
                    + (direct ? "fd" : String.valueOf(after[1])) + " | " + bytesAfter + " |");
        } finally {
            Configurator.shutdown(context);
            OUT.startSetup();
            ERR.startSetup();
            report.flush();
        }
    }

    private static String sizes(final long[] snapshot) {
        if (snapshot[0] == 0) {
            return "none";
        }
        return snapshot[3] == snapshot[4] ? String.valueOf(snapshot[3]) : snapshot[3] + " to " + snapshot[4];
    }

    private static void twoConsoles() throws IOException {
        caseNumber++;
        final File configuration = writeConfiguration(
                "    <Console name=\"SMALL\" target=\"SYSTEM_OUT\" immediateFlush=\"false\" bufferSize=\"8192\">\n"
                        + "      <PatternLayout pattern=\"%m%n\"/>\n    </Console>\n"
                        + "    <Console name=\"LARGE\" target=\"SYSTEM_OUT\" immediateFlush=\"false\" bufferSize=\"16384\">\n"
                        + "      <PatternLayout pattern=\"%m%n\"/>\n    </Console>\n",
                "      <AppenderRef ref=\"SMALL\"/>\n      <AppenderRef ref=\"LARGE\"/>\n");
        OUT.startSetup();
        ERR.startSetup();
        final LoggerContext context = Configurator.initialize("case-" + caseNumber, null, configuration.toURI());
        try {
            final Appender small = context.getConfiguration().getAppender("SMALL");
            final Appender large = context.getConfiguration().getAppender("LARGE");
            if (!(small instanceof AbstractOutputStreamAppender) || !(large instanceof AbstractOutputStreamAppender)) {
                report.println("no appender built: " + ERR.outsideEvents());
                return;
            }
            final OutputStreamManager smallManager = ((AbstractOutputStreamAppender<?>) small).getManager();
            final OutputStreamManager largeManager = ((AbstractOutputStreamAppender<?>) large).getManager();
            report.println("SMALL: manager " + smallManager.getName() + ", buffer capacity "
                    + smallManager.getByteBuffer().capacity());
            report.println("LARGE: manager " + largeManager.getName() + ", buffer capacity "
                    + largeManager.getByteBuffer().capacity());
            report.println("same manager instance: " + (smallManager == largeManager));
            final Logger logger = context.getLogger("repro");
            OUT.startEvents();
            for (int i = 0; i < EVENTS; i++) {
                logger.info(message(i));
            }
            final long[] before = OUT.snapshot();
            Configurator.shutdown(context);
            final long[] after = OUT.snapshot();
            report.println(EVENTS + " events to both appenders, " + (2L * EVENTS * EVENT_BYTES) + " bytes: before stop "
                    + before[0] + " writes (" + sizes(before) + " bytes), " + before[1] + " flushes, " + before[2]
                    + " bytes; after stop " + after[0] + " writes, " + after[1] + " flushes, " + after[2] + " bytes");
        } finally {
            Configurator.shutdown(context);
            OUT.startSetup();
            ERR.startSetup();
            report.flush();
        }
    }

    private static void siblings() throws IOException {
        report.println("| appender | immediateFlush configured | appender.getImmediateFlush() | honoured |");
        report.println("|---|---|---|---|");
        final String dir = new File(work, "siblings").getPath().replace('\\', '/');
        final ServerSocket listener = new ServerSocket(0, 4, InetAddress.getLoopbackAddress());
        final String[][] elements = {
            {"Console", "<Console name=\"S\" target=\"SYSTEM_OUT\" %s><PatternLayout pattern=\"%%m%%n\"/></Console>"},
            {"File", "<File name=\"S\" fileName=\"" + dir + "/file-%s.log\" %s><PatternLayout pattern=\"%%m%%n\"/></File>"},
            {
                "RollingFile",
                "<RollingFile name=\"S\" fileName=\"" + dir + "/rolling-%s.log\" filePattern=\"" + dir
                        + "/rolling-%s-%%i.log\" %s><PatternLayout pattern=\"%%m%%n\"/>"
                        + "<SizeBasedTriggeringPolicy size=\"10 MB\"/></RollingFile>"
            },
            {
                "RandomAccessFile",
                "<RandomAccessFile name=\"S\" fileName=\"" + dir
                        + "/raf-%s.log\" %s><PatternLayout pattern=\"%%m%%n\"/></RandomAccessFile>"
            },
            {
                "RollingRandomAccessFile",
                "<RollingRandomAccessFile name=\"S\" fileName=\"" + dir + "/rraf-%s.log\" filePattern=\"" + dir
                        + "/rraf-%s-%%i.log\" %s><PatternLayout pattern=\"%%m%%n\"/>"
                        + "<SizeBasedTriggeringPolicy size=\"10 MB\"/></RollingRandomAccessFile>"
            },
            {
                "MemoryMappedFile",
                "<MemoryMappedFile name=\"S\" fileName=\"" + dir
                        + "/mmap-%s.log\" regionLength=\"4096\" %s><PatternLayout pattern=\"%%m%%n\"/></MemoryMappedFile>"
            },
            {
                "Socket (TCP, loopback listener in this JVM, nothing sent)",
                "<Socket name=\"S\" host=\"127.0.0.1\" port=\"" + listener.getLocalPort()
                        + "\" protocol=\"TCP\" %s><PatternLayout pattern=\"%%m%%n\"/></Socket>"
            },
            {
                "Socket (UDP, loopback, nothing sent)",
                "<Socket name=\"S\" host=\"127.0.0.1\" port=\"45454\" protocol=\"UDP\" %s>"
                        + "<PatternLayout pattern=\"%%m%%n\"/></Socket>"
            },
            {
                "Syslog (UDP, loopback, nothing sent)",
                "<Syslog name=\"S\" host=\"127.0.0.1\" port=\"45455\" protocol=\"UDP\" %s/>"
            }
        };
        for (final String[] element : elements) {
            for (final String configured : new String[] {"true", "false"}) {
                caseNumber++;
                final String attribute = "immediateFlush=\"" + configured + "\"";
                final long placeholders = element[1].split("%s", -1).length - 1;
                final Object[] arguments = new Object[(int) placeholders];
                for (int i = 0; i < arguments.length; i++) {
                    arguments[i] = i == arguments.length - 1 ? attribute : configured;
                }
                final File configuration = writeConfiguration(
                        "    " + String.format(element[1], arguments) + "\n", "      <AppenderRef ref=\"S\"/>\n");
                OUT.startSetup();
                ERR.startSetup();
                String actual;
                final LoggerContext context =
                        Configurator.initialize("case-" + caseNumber, null, configuration.toURI());
                try {
                    final Appender appender = context.getConfiguration().getAppender("S");
                    actual = appender instanceof AbstractOutputStreamAppender
                            ? String.valueOf(((AbstractOutputStreamAppender<?>) appender).getImmediateFlush())
                            : "no appender built: " + ERR.outsideEvents();
                } catch (final Throwable t) {
                    actual = "failed: " + t;
                } finally {
                    Configurator.shutdown(context);
                }
                siblingRow(element[0], configured, actual);
            }
        }
        for (final boolean configured : new boolean[] {true, false}) {
            siblingRow(
                    "OutputStream (builder, programmatic; 100 events: flush() calls on the target stream)",
                    String.valueOf(configured),
                    outputStreamAppender(configured));
        }
        listener.close();
        OUT.startSetup();
        ERR.startSetup();
    }

    private static void siblingRow(final String appender, final String configured, final String actual) {
        final String honoured = actual.startsWith("true") || actual.startsWith("false")
                ? String.valueOf(actual.startsWith(configured))
                : "n/a";
        report.println("| " + appender + " | " + configured + " | " + actual + " | " + honoured + " |");
        report.flush();
    }

    private static String outputStreamAppender(final boolean immediateFlush) {
        final Counting stream = new Counting();
        try {
            final Class<?> type = Class.forName("org.apache.logging.log4j.core.appender.OutputStreamAppender");
            Object builder = type.getMethod("newBuilder").invoke(null);
            builder = call(builder, "setName", "O-" + immediateFlush);
            builder = call(builder, "setTarget", stream);
            builder = call(builder, "setLayout", PatternLayout.createDefaultLayout());
            builder = call(builder, "setImmediateFlush", immediateFlush);
            final AbstractOutputStreamAppender<?> appender =
                    (AbstractOutputStreamAppender<?>) call(builder, "build", null);
            appender.start();
            stream.startEvents();
            for (int i = 0; i < EVENTS; i++) {
                final LogEvent event = Log4jLogEvent.newBuilder()
                        .setLoggerName("repro")
                        .setLevel(Level.INFO)
                        .setMessage(new SimpleMessage(message(i)))
                        .build();
                appender.append(event);
            }
            final long[] before = stream.snapshot();
            final boolean reported = appender.getImmediateFlush();
            appender.stop();
            return reported + " (" + before[1] + " flushes, " + before[0] + " writes, " + before[2]
                    + " bytes before stop)";
        } catch (final Throwable t) {
            return "failed: " + t;
        }
    }

    private static Object call(final Object target, final String name, final Object argument) throws Exception {
        final List<Method> candidates = new ArrayList<>();
        for (final Method method : target.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == (argument == null ? 0 : 1)) {
                candidates.add(method);
            }
        }
        for (final Method method : candidates) {
            if (argument == null) {
                return method.invoke(target);
            }
            final Class<?> parameter = method.getParameterTypes()[0];
            if (parameter.isInstance(argument) || parameter == boolean.class && argument instanceof Boolean) {
                return method.invoke(target, argument);
            }
        }
        throw new NoSuchMethodException(name + " on " + target.getClass());
    }
}
