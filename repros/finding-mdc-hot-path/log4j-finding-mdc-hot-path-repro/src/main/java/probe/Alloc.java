package probe;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Locale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public final class Alloc {
    static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    public static void main(final String[] args) throws Exception {
        final String label = args[0];
        watchdog();
        final Logger logger = LogManager.getLogger("probe");
        final String context = LogManager.getContext(false).getClass().getSimpleName();
        final Object map = ThreadContext.getThreadContextMap();
        final String mapName = map == null ? "DefaultThreadContextMap" : map.getClass().getSimpleName();
        if (Boolean.getBoolean("probe.check")) {
            fill(2);
            logger.info("hello");
            LogManager.shutdown();
            final String line = String.join("|", Files.readAllLines(Paths.get(System.getProperty("probe.file"))));
            System.out.printf("CHECK %s ctx=%s map=%s line=[%s]%n", label, context, mapName, line);
            return;
        }
        final int warm = Integer.getInteger("probe.warm", 300_000);
        final int count = Integer.getInteger("probe.n", 300_000);
        final int rounds = Integer.getInteger("probe.rounds", 3);
        for (final String sizeText : System.getProperty("probe.entries", "0,5,20").split(",")) {
            final int size = Integer.parseInt(sizeText.trim());
            fill(size);
            run(logger, warm);
            final long[] app = new long[rounds];
            final long[] background = new long[rounds];
            for (int round = 0; round < rounds; round++) {
                drain();
                final long backgroundBefore = others();
                final long before = THREADS.getCurrentThreadAllocatedBytes();
                run(logger, count);
                final long after = THREADS.getCurrentThreadAllocatedBytes();
                drain();
                app[round] = after - before;
                background[round] = others() - backgroundBefore;
            }
            System.out.printf(
                    "RESULT %s entries=%d app_B=%s bg_B=%s ctx=%s map=%s%n",
                    label, size, range(app, count), range(background, count), context, mapName);
        }
        LogManager.shutdown();
    }

    static void fill(final int size) {
        ThreadContext.clearMap();
        for (int i = 0; i < size; i++) {
            ThreadContext.put(String.format(Locale.ROOT, "key%02d", i), "value-" + i + "-abcdefgh");
        }
    }

    private static void run(final Logger logger, final int count) {
        for (int i = 0; i < count; i++) {
            logger.info("hello");
        }
    }

    static long others() {
        final long self = Thread.currentThread().getId();
        final long[] ids = THREADS.getAllThreadIds();
        final long[] bytes = THREADS.getThreadAllocatedBytes(ids);
        long sum = 0;
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] != self && bytes[i] > 0) {
                sum += bytes[i];
            }
        }
        return sum;
    }

    static void drain() throws InterruptedException {
        long previous = others();
        final int polls = Integer.getInteger("probe.drainPolls", 250);
        for (int i = 0; i < polls; i++) {
            Thread.sleep(40);
            final long current = others();
            if (current == previous) {
                return;
            }
            previous = current;
        }
    }

    static String range(final long[] values, final int count) {
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        for (final long value : values) {
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        return String.format(Locale.ROOT, "%.1f..%.1f", (double) min / count, (double) max / count);
    }

    static void watchdog() {
        final Thread thread = new Thread(() -> {
            try {
                Thread.sleep(Long.getLong("probe.maxMillis", 60_000L));
            } catch (final InterruptedException e) {
                return;
            }
            System.out.println("TIMEOUT");
            Runtime.getRuntime().halt(3);
        });
        thread.setDaemon(true);
        thread.start();
    }
}
