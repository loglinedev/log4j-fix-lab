package repro;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.MemoryMappedFileAppender;
import org.apache.logging.log4j.core.appender.OutputStreamAppender;
import org.apache.logging.log4j.core.appender.RandomAccessFileAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.util.PropertiesUtil;

public final class Main {

    private static final String MSG = "event-0123456789-0123456789-0123456789-0123456789-0123456789";

    public static void main(final String[] args) throws Exception {
        final String mode = args[0];
        if ("count".equals(mode)) {
            count(Integer.parseInt(args[1]));
        } else if ("crashchild".equals(mode)) {
            crashChild(Integer.parseInt(args[1]));
        } else if ("bench".equals(mode)) {
            bench(Integer.parseInt(args[1]), Integer.parseInt(args[2]));
        } else {
            throw new IllegalArgumentException(mode);
        }
    }

    private static String outdir() {
        return System.getProperty("outdir");
    }

    private static LoggerContext start(final String resource) {
        final LoggerContext ctx = Configurator.initialize(
                "repro", Main.class.getClassLoader(), Main.class.getClassLoader().getResource(resource).toString());
        System.out.println("log4j-core " + LoggerContext.class.getPackage().getImplementationVersion() + " · java "
                + System.getProperty("java.version") + " · " + System.getProperty("os.name") + " "
                + System.getProperty("os.arch") + " · directEncoders="
                + PropertiesUtil.getProperties().getBooleanProperty("log4j2.enable.direct.encoders", true));
        return ctx;
    }

    private static long newlines(final String file) throws IOException {
        long n = 0;
        for (final byte b : Files.readAllBytes(Paths.get(file))) {
            if (b == '\n') {
                n++;
            }
        }
        return n;
    }

    private static String otherProcessLineCount(final String file) throws Exception {
        final Process p = new ProcessBuilder("/usr/bin/grep", "-a", "-c", "event-", file)
                .redirectErrorStream(true)
                .start();
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = p.getInputStream()) {
            final byte[] buf = new byte[256];
            int r;
            while ((r = in.read(buf)) > 0 && out.size() < 4096) {
                out.write(buf, 0, r);
            }
        }
        p.waitFor(30, TimeUnit.SECONDS);
        return out.toString().trim();
    }

    private static void count(final int n) throws Exception {
        final String out = outdir();
        final String[] cases = {"default", "true", "false", "async", "asyncdefault", "remap"};
        final String[] configured = {"absent", "true", "false", "false, behind <Async>", "absent, behind <Async>", "true, regionLength=4096"};
        final CountingManager[] managers = new CountingManager[cases.length];
        for (int i = 0; i < cases.length; i++) {
            managers[i] = CountingManager.register(out + "/mmf-" + cases[i] + ".log", "remap".equals(cases[i]) ? 4096 : 1 << 20);
        }
        final LoggerContext ctx = start("log4j2-count.xml");
        System.out.println();
        System.out.println("A. XML configuration, " + n + " events per appender, synchronous loggers unless noted");
        System.out.println(
                "| immediateFlush in XML | appender.getImmediateFlush() | counting manager in use | flush() = force() calls | force() per event | mean ms per force() | drain() = remap calls | lines another process reads before stop |");
        System.out.println("|---|---|---|---:|---:|---:|---:|---:|");
        for (int i = 0; i < cases.length; i++) {
            final String file = out + "/mmf-" + cases[i] + ".log";
            final MemoryMappedFileAppender appender = (MemoryMappedFileAppender)
                    ctx.getConfiguration().getAppender("MMF_" + cases[i].toUpperCase());
            final Logger logger = ctx.getLogger(cases[i]);
            final long before = managers[i].flushCalls.get();
            for (int e = 0; e < n; e++) {
                logger.info(MSG);
            }
            if (cases[i].startsWith("async")) {
                final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                while (newlines(file) < n && System.nanoTime() < deadline) {
                    Thread.sleep(20);
                }
            }
            final long calls = managers[i].flushCalls.get() - before;
            final String perForce = calls == 0
                    ? "n/a"
                    : String.format("%.3f", managers[i].flushNanos.get() / 1e6 / managers[i].flushCalls.get());
            System.out.println("| " + configured[i] + " | " + appender.getImmediateFlush() + " | "
                    + (appender.getManager() == managers[i]) + " | " + calls + " | "
                    + String.format("%.3f", (double) calls / n) + " | " + perForce + " | "
                    + managers[i].drainCalls.get() + " | " + otherProcessLineCount(file) + " |");
        }

        System.out.println();
        System.out.println("B. Flags from the three ways to build the appender, and two neighbours");
        System.out.println("| How it is built | getImmediateFlush() | manager.isImmediateFlush() |");
        System.out.println("|---|---|---|");
        for (final String c : new String[] {"default", "true", "false"}) {
            final MemoryMappedFileAppender a = (MemoryMappedFileAppender)
                    ctx.getConfiguration().getAppender("MMF_" + c.toUpperCase());
            System.out.println("| XML, immediateFlush " + ("default".equals(c) ? "absent" : c) + " | "
                    + a.getImmediateFlush() + " | (counting manager) |");
        }
        final MemoryMappedFileAppender builderDefault = MemoryMappedFileAppender.newBuilder()
                .setName("builder-default")
                .setFileName(out + "/mmf-builder-default.log")
                .setRegionLength(4096)
                .build();
        System.out.println("| newBuilder(), setImmediateFlush not called | " + builderDefault.getImmediateFlush()
                + " | " + builderDefault.getManager().isImmediateFlush() + " |");
        builderDefault.stop();
        for (final boolean flag : new boolean[] {true, false}) {
            final MemoryMappedFileAppender b = MemoryMappedFileAppender.newBuilder()
                    .setName("builder-" + flag)
                    .setFileName(out + "/mmf-builder-" + flag + ".log")
                    .setRegionLength(4096)
                    .setImmediateFlush(flag)
                    .build();
            System.out.println("| newBuilder().setImmediateFlush(" + flag + ") | " + b.getImmediateFlush() + " | "
                    + b.getManager().isImmediateFlush() + " |");
            b.stop();
        }
        @SuppressWarnings("deprecation")
        final MemoryMappedFileAppender factoryDefault = MemoryMappedFileAppender.createAppender(
                out + "/mmf-factory-default.log",
                null,
                "factory-default",
                null,
                "4096",
                null,
                null,
                null,
                null,
                null,
                ctx.getConfiguration());
        System.out.println("| deprecated createAppender(...), immediateFlush null | "
                + factoryDefault.getImmediateFlush() + " | "
                + factoryDefault.getManager().isImmediateFlush() + " |");
        factoryDefault.stop();
        final RandomAccessFileAppender raf = RandomAccessFileAppender.newBuilder()
                .setName("raf")
                .setFileName(out + "/raf-false.log")
                .setImmediateFlush(false)
                .build();
        System.out.println("| RandomAccessFile newBuilder().setImmediateFlush(false) | " + raf.getImmediateFlush()
                + " | n/a |");
        raf.stop();
        final OutputStreamAppender os = OutputStreamAppender.newBuilder()
                .setName("os")
                .setTarget(new ByteArrayOutputStream())
                .setImmediateFlush(false)
                .build();
        System.out.println("| OutputStream newBuilder().setImmediateFlush(false) | " + os.getImmediateFlush()
                + " | n/a |");
        os.stop();

        Configurator.shutdown(ctx);
        for (final CountingManager m : managers) {
            m.close();
        }
        System.out.println();
        System.out.println("C. After stop: file lengths (bytes), the unused tail of the region is cut on close");
        for (final String c : cases) {
            final File f = new File(out + "/mmf-" + c + ".log");
            System.out.println("mmf-" + c + ".log " + f.length() + " bytes, " + newlines(f.getPath()) + " lines");
        }
    }

    private static void crashChild(final int n) {
        System.setProperty("flush", "false");
        final LoggerContext ctx = start("log4j2-bench.xml");
        final Logger logger = ctx.getLogger("crash");
        for (int e = 0; e < n; e++) {
            logger.info(MSG);
        }
        final Appender a = ctx.getConfiguration().getAppender("MMF");
        System.out.println("child logged " + n + " events with immediateFlush=false, getImmediateFlush()="
                + ((MemoryMappedFileAppender) a).getImmediateFlush() + ", now Runtime.halt(137): no stop, no close");
        System.out.flush();
        Runtime.getRuntime().halt(137);
    }

    private static void bench(final int warmup, final int n) {
        final LoggerContext ctx = start(
                System.getProperty("flush") == null ? "log4j2-bench-default.xml" : "log4j2-bench.xml");
        final Logger logger = ctx.getLogger("bench");
        final MemoryMappedFileAppender a =
                (MemoryMappedFileAppender) ctx.getConfiguration().getAppender("MMF");
        for (int e = 0; e < warmup; e++) {
            logger.info(MSG);
        }
        final com.sun.management.ThreadMXBean tmx =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        final long tid = Thread.currentThread().getId();
        final long allocBefore = tmx.getThreadAllocatedBytes(tid);
        final long start = System.nanoTime();
        for (int e = 0; e < n; e++) {
            logger.info(MSG);
        }
        final long nanos = System.nanoTime() - start;
        final long alloc = tmx.getThreadAllocatedBytes(tid) - allocBefore;
        System.out.println(String.format(
                "RESULT configured=%s getImmediateFlush=%s warmup=%d n=%d ns/event=%.0f events/s=%.0f B/event=%.2f",
                System.getProperty("flush", "absent"),
                a.getImmediateFlush(),
                warmup,
                n,
                (double) nanos / n,
                n * 1e9 / nanos,
                (double) alloc / n));
        Configurator.shutdown(ctx);
    }

    private Main() {}
}
