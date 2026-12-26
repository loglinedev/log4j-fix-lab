import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractOutputStreamAppender;
import org.apache.logging.log4j.core.appender.OutputStreamManager;
import org.apache.logging.log4j.core.appender.rolling.RollingFileManager;

public class Repro {

    static final int THRESHOLD = 1024 * 1024;

    public static void main(final String[] args) throws Exception {
        final String mode = args[0];
        final File dir = new File(System.getProperty("repro.dir"));
        final File active = new File(dir, "app.log");
        switch (mode) {
            case "lock":
                lock(dir, active, false);
                break;
            case "lockroll":
                lock(dir, active, true);
                break;
            case "sizefail":
                sizeFail(active);
                break;
            case "perf":
                perf(active, Integer.parseInt(args[1]), Integer.parseInt(args[2]));
                break;
            default:
                throw new IllegalArgumentException(mode);
        }
        LogManager.shutdown();
    }

    static RollingFileManager manager() {
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final AbstractOutputStreamAppender<?> appender = ctx.getConfiguration().getAppender("R");
        return (RollingFileManager) appender.getManager();
    }

    static String repeat(final char c, final int n) {
        final char[] a = new char[n];
        Arrays.fill(a, c);
        return new String(a);
    }

    static void lock(final File dir, final File active, final boolean rollAfterRestore) throws IOException {
        final StringBuilder sb = new StringBuilder();
        while (sb.length() < THRESHOLD - 10) {
            sb.append(repeat('x', 99)).append('\n');
        }
        sb.setLength(THRESHOLD - 10);
        Files.write(active.toPath(), sb.toString().getBytes(StandardCharsets.US_ASCII));
        final Logger logger = LogManager.getLogger("repro");
        final RollingFileManager m = manager();
        System.out.println("appender manager: " + m.getClass().getSimpleName());
        logger.info(repeat('c', 99));
        System.out.println("1 crossed threshold: size=" + m.getFileSize() + " file=" + active.length());
        final boolean ro = active.setWritable(false) & dir.setWritable(false);
        System.out.println("2 made app.log and its directory read-only: " + ro);
        logger.info("trigger");
        System.out.println("3 rollover attempted while read-only: size=" + m.getFileSize() + " file=" + active.length());
        dir.setWritable(true);
        active.setWritable(true);
        final long lengthAtRestore = active.length();
        System.out.println("4 write access restored: file=" + lengthAtRestore);
        if (rollAfterRestore) {
            m.rollover();
            System.out.println("4b manager.rollover() called, as a time-based trigger would: files=" + String.join(" ", dir.list()));
        }
        logger.info("marker");
        for (int i = 0; i < 100; i++) {
            logger.info("after-" + i);
        }
        final long sizeCounter = m.getFileSize();
        final long activeLength = active.length();
        System.out.println("5 after marker + 100 events: active file=" + activeLength + " sizeCounter=" + sizeCounter);
        LogManager.shutdown();
        final String[] names = dir.list();
        Arrays.sort(names);
        long markers = 0;
        long after = 0;
        final StringBuilder where = new StringBuilder();
        for (final String name : names) {
            final File f = new File(dir, name);
            final List<String> lines = readLines(f);
            final long mk = lines.stream().filter("marker"::equals).count();
            final long af = lines.stream().filter(l -> l.startsWith("after-")).count();
            markers += mk;
            after += af;
            where.append(' ').append(name).append('(').append(f.length()).append(" B, marker=").append(mk)
                    .append(", after=").append(af).append(')');
        }
        System.out.println("6 files after shutdown:" + where);
        System.out.println("RESULT " + (markers == 1 && after == 100 ? "RECOVERED" : "EVENTS-LOST")
                + " marker=" + markers + " after-lines=" + after
                + " sizeCounter=" + sizeCounter + " activeFile=" + activeLength
                + " match=" + (sizeCounter == activeLength));
    }

    static List<String> readLines(final File f) throws IOException {
        if (f.getName().endsWith(".gz")) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                    new java.util.zip.GZIPInputStream(new java.io.FileInputStream(f)), StandardCharsets.US_ASCII))) {
                final List<String> out = new java.util.ArrayList<>();
                String line;
                while ((line = r.readLine()) != null) {
                    out.add(line);
                }
                return out;
            }
        }
        return Files.readAllLines(f.toPath(), StandardCharsets.US_ASCII);
    }

    static final class FailingStream extends OutputStream {
        final OutputStream delegate;
        volatile boolean fail;

        FailingStream(final OutputStream delegate) {
            this.delegate = delegate;
        }

        @Override
        public void write(final int b) throws IOException {
            write(new byte[] {(byte) b}, 0, 1);
        }

        @Override
        public void write(final byte[] b, final int off, final int len) throws IOException {
            if (fail) {
                throw new IOException("simulated write failure");
            }
            delegate.write(b, off, len);
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }

    static void sizeFail(final File active) throws Exception {
        final Logger logger = LogManager.getLogger("repro");
        final RollingFileManager m = manager();
        logger.info("ok-1");
        logger.info("ok-2");
        final Field f = OutputStreamManager.class.getDeclaredField("outputStream");
        f.setAccessible(true);
        final FailingStream fs = new FailingStream((OutputStream) f.get(m));
        f.set(m, fs);
        System.out.println("1 two good events: size=" + m.getFileSize() + " file=" + active.length());
        fs.fail = true;
        for (int i = 0; i < 5; i++) {
            logger.info("lost-" + i);
        }
        System.out.println("2 five failed writes: size=" + m.getFileSize() + " file=" + active.length());
        fs.fail = false;
        logger.info("ok-3");
        System.out.println("3 one more good event: size=" + m.getFileSize() + " file=" + active.length());
        System.out.println("RESULT sizeCounter=" + m.getFileSize() + " fileLength=" + active.length()
                + " match=" + (m.getFileSize() == active.length()));
    }

    static void perf(final File active, final int warm, final int n) {
        final Logger logger = LogManager.getLogger("repro");
        for (int i = 0; i < warm; i++) {
            logger.info("warm-up event of about sixty bytes, padded to length ......");
        }
        final com.sun.management.ThreadMXBean tmx =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        final long id = Thread.currentThread().getId();
        final long a0 = tmx.getThreadAllocatedBytes(id);
        final long t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            logger.info("measured event of about sixty bytes, padded to length .....");
        }
        final long t1 = System.nanoTime();
        final long a1 = tmx.getThreadAllocatedBytes(id);
        System.out.printf("RESULT ns/event=%.1f bytes/event=%.2f events=%d file=%d%n",
                (t1 - t0) / (double) n, (a1 - a0) / (double) n, n, active.length());
    }
}
