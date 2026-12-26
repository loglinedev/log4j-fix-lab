import java.io.Serializable;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AppenderLoggingException;
import org.apache.logging.log4j.core.appender.db.AbstractDatabaseAppender;
import org.apache.logging.log4j.core.appender.db.AbstractDatabaseManager;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

public class Repro {

    private static final String H2_URL = "jdbc:h2:mem:missing;IFEXISTS=TRUE";
    private static final int EVENTS = 3;
    private static final Map<String, Integer> STATUS = new LinkedHashMap<>();

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        final boolean strict = scenario.endsWith("-strict");
        StatusLogger.getLogger().registerListener(new Recorder());
        final Path work = Files.createTempDirectory(java.nio.file.Paths.get("target"), "work-");
        final LoggerContext ctx;
        final String appenderName;
        if (scenario.startsWith("stub")) {
            ctx = start(work, "<Configuration status=\"OFF\" shutdownHook=\"disable\"><Loggers><Root level=\"info\"/></Loggers></Configuration>");
            final StubAppender appender = new StubAppender("STUB", !strict, new StubManager("STUB"));
            appender.start();
            final Configuration config = ctx.getConfiguration();
            config.addAppender(appender);
            config.getRootLogger().addAppender(appender, null, null);
            ctx.updateLoggers();
            appenderName = "STUB";
        } else if (scenario.startsWith("cassandra")) {
            final int port = closedPort();
            ctx = start(
                    work,
                    "<Configuration status=\"OFF\" shutdownHook=\"disable\"><Appenders>"
                            + "<Cassandra name=\"DB\" clusterName=\"repro\" keyspace=\"repro\" table=\"logs\" ignoreExceptions=\""
                            + !strict + "\"><SocketAddress host=\"127.0.0.1\" port=\"" + port + "\"/>"
                            + "<ColumnMapping name=\"message\" pattern=\"%m\"/></Cassandra></Appenders>"
                            + "<Loggers><Root level=\"info\"><AppenderRef ref=\"DB\"/></Root></Loggers></Configuration>");
            appenderName = "DB";
        } else {
            ctx = start(
                    work,
                    "<Configuration status=\"OFF\" shutdownHook=\"disable\"><Appenders>"
                            + "<JDBC name=\"DB\" tableName=\"logs\" ignoreExceptions=\"" + !strict + "\">"
                            + "<DriverManager connectionString=\"" + H2_URL + "\"/>"
                            + "<Column name=\"message\" pattern=\"%m\"/></JDBC></Appenders>"
                            + "<Loggers><Root level=\"info\"><AppenderRef ref=\"DB\"/></Root></Loggers></Configuration>");
            appenderName = "DB";
        }
        final Appender appender = ctx.getConfiguration().getAppender(appenderName);
        if (appender == null) {
            System.out.println("startup: appender " + appenderName + " was not built");
        } else {
            final AbstractDatabaseManager manager = ((AbstractDatabaseAppender<?>) appender).getManager();
            System.out.println("startup: appender started=" + appender.isStarted() + " ignoreExceptions="
                    + appender.ignoreExceptions() + " manager=" + manager.getClass().getSimpleName()
                    + " manager.isRunning=" + manager.isRunning());
        }
        dumpStatus("status lines during startup");
        final Logger logger = ctx.getLogger("repro");
        for (int i = 1; i <= EVENTS; i++) {
            final long t0 = System.nanoTime();
            String outcome = "returned normally";
            try {
                logger.info("event {}", i);
            } catch (final Throwable t) {
                outcome = "threw " + t.getClass().getName() + ": " + firstLine(t.getMessage());
            }
            System.out.println("write " + i + ": " + outcome + " (" + millis(t0) + " ms)");
        }
        dumpStatus("status lines during the " + EVENTS + " writes");
        if (scenario.startsWith("stub")) {
            System.out.println("stub: writeInternal calls=" + StubManager.writeInternalCalls + " shutdownInternal calls="
                    + StubManager.shutdownInternalCalls + " (before stop)");
        }
        final long t0 = System.nanoTime();
        String stop;
        try {
            stop = "returned " + ctx.stop(10, TimeUnit.SECONDS);
        } catch (final Throwable t) {
            stop = "threw " + t.getClass().getName() + ": " + firstLine(t.getMessage());
        }
        System.out.println("stop(10 s): " + stop + " (" + millis(t0) + " ms)");
        dumpStatus("status lines during stop");
        if (scenario.startsWith("stub")) {
            System.out.println("stub: shutdownInternal calls=" + StubManager.shutdownInternalCalls + " (after stop)");
        }
        Thread.sleep(3000);
        System.out.println("non-daemon threads 3 s after stop: " + nonDaemonThreads());
        final Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(12000);
            } catch (final InterruptedException e) {
                return;
            }
            System.out.println("still alive 12 s after main returned; non-daemon threads: " + nonDaemonThreads());
            System.out.flush();
            Runtime.getRuntime().halt(3);
        });
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static LoggerContext start(final Path work, final String xml) throws Exception {
        final Path config = work.resolve("log4j2.xml");
        Files.write(config, xml.getBytes(StandardCharsets.UTF_8));
        final LoggerContext ctx = new LoggerContext("repro", null, config.toUri());
        ctx.start();
        return ctx;
    }

    private static int closedPort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static List<String> nonDaemonThreads() {
        final List<String> names = new ArrayList<>();
        for (final Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && !thread.isDaemon() && thread != Thread.currentThread()
                    && !"DestroyJavaVM".equals(thread.getName()) && !"main".equals(thread.getName())) {
                names.add(thread.getName());
            }
        }
        java.util.Collections.sort(names);
        return names;
    }

    private static long millis(final long t0) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
    }

    private static String firstLine(final String text) {
        if (text == null) {
            return "null";
        }
        final String line = text.split("\n", 2)[0];
        return line.length() > 170 ? line.substring(0, 170) + "…" : line;
    }

    private static void dumpStatus(final String title) {
        synchronized (STATUS) {
            System.out.println(title + ": " + (STATUS.isEmpty() ? "none" : ""));
            for (final Map.Entry<String, Integer> entry : STATUS.entrySet()) {
                System.out.println("    " + entry.getValue() + " x " + entry.getKey());
            }
            STATUS.clear();
        }
    }

    private static final class Recorder implements StatusListener {
        @Override
        public void log(final StatusData data) {
            final Throwable thrown = data.getThrowable();
            final String key = data.getLevel() + " " + firstLine(data.getMessage().getFormattedMessage())
                    + (thrown == null ? "" : " [" + thrown.getClass().getSimpleName() + ": " + firstLine(thrown.getMessage()) + "]");
            synchronized (STATUS) {
                STATUS.merge(key, 1, Integer::sum);
            }
        }

        @Override
        public Level getStatusLevel() {
            return Level.WARN;
        }

        @Override
        public void close() {}
    }

    static final class StubManager extends AbstractDatabaseManager {
        static int writeInternalCalls;
        static int shutdownInternalCalls;
        private Connection connection;

        StubManager(final String name) {
            super(name, 0);
        }

        @Override
        protected void startupInternal() throws Exception {
            connection = DriverManager.getConnection(H2_URL);
        }

        @Override
        protected boolean shutdownInternal() throws Exception {
            shutdownInternalCalls++;
            if (connection != null) {
                connection.close();
            }
            return true;
        }

        @Override
        protected void connectAndStart() {}

        @Override
        protected void writeInternal(final LogEvent event, final Serializable serializable) {
            writeInternalCalls++;
            if (!isRunning() || connection == null) {
                throw new AppenderLoggingException("Cannot write logging event; stub manager not connected to the database.");
            }
        }

        @Override
        protected boolean commitAndClose() {
            return true;
        }
    }

    static final class StubAppender extends AbstractDatabaseAppender<StubManager> {
        StubAppender(final String name, final boolean ignoreExceptions, final StubManager manager) {
            super(name, null, null, ignoreExceptions, manager);
        }
    }
}
