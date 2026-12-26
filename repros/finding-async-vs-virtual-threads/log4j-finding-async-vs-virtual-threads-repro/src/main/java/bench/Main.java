package bench;

import java.io.BufferedReader;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public final class Main {

    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    public static void main(final String[] args) throws Exception {
        final String config = args[0];
        final String kind = args[1];
        final int threadCount = Integer.parseInt(args[2]);
        final int total = Integer.parseInt(args[3]);
        final Path result = Path.of(args[4]);
        final int perThread = total / threadCount;
        final int measured = perThread * threadCount;
        final String sink = System.getProperty("bench.sink");
        final Path logFile = Path.of(System.getProperty("bench.out"), "bench.log");
        Files.deleteIfExists(logFile);
        System.setProperty("log4j2.configurationFile", "cfg/" + config + ".xml");
        System.setProperty("log4j.configuration.location", "cfg/" + config + ".xml");
        final Logger logger = LogManager.getLogger("bench");

        final int warmThreads = 8;
        final int warmPerThread = Integer.getInteger("bench.warmPerThread", 25_000);
        final Phase warm = new Phase(logger, "platform", warmThreads, warmPerThread, "warm");
        warm.start();
        warm.release();
        warm.awaitDone();
        warm.finish();
        Thread.sleep(500);

        final Phase phase = new Phase(logger, kind, threadCount, perThread, "order");
        phase.start();
        final long allocBefore = THREADS.getTotalThreadAllocatedBytes();
        final long t0 = System.nanoTime();
        phase.release();
        phase.awaitDone();
        final long handedOver = System.nanoTime();
        long received = 0;
        long drained;
        if (sink == null) {
            LogManager.shutdown();
            drained = System.nanoTime();
        } else {
            final long expected = (long) warmThreads * warmPerThread + measured;
            long lastChange = System.nanoTime();
            drained = lastChange;
            while (received < expected && System.nanoTime() - lastChange < 10_000_000_000L) {
                final long now = sinkCount(sink);
                if (now != received) {
                    received = now;
                    lastChange = System.nanoTime();
                    drained = lastChange;
                }
                if (received < expected) {
                    Thread.sleep(100);
                }
            }
            LogManager.shutdown();
            received = sinkCount(sink) - (long) warmThreads * warmPerThread;
        }
        final long allocAfter = THREADS.getTotalThreadAllocatedBytes();
        for (int i = 0; i < 4; i++) {
            System.gc();
            Thread.sleep(200);
        }
        final long heapHeld = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        final long[] latencies = phase.latencies();
        phase.finish();
        Arrays.sort(latencies);

        long written = received;
        if (sink == null) {
            try (BufferedReader reader = Files.newBufferedReader(logFile, StandardCharsets.ISO_8859_1)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.contains(" order ")) {
                        written++;
                    }
                }
            }
        }
        final String line = String.format(
                Locale.ROOT,
                "%s\t%s\t%d\t%d\t%d\t%.0f\t%.0f\t%.1f\t%d\t%d\t%d\t%d\t%.1f%n",
                config,
                kind,
                threadCount,
                measured,
                written,
                (handedOver - t0) / 1e6,
                (drained - t0) / 1e6,
                (allocAfter - allocBefore) / (double) measured,
                percentile(latencies, 0.50),
                percentile(latencies, 0.99),
                percentile(latencies, 0.999),
                latencies[latencies.length - 1],
                heapHeld / 1e6);
        Files.writeString(result, line);
        System.exit(0);
    }

    private static long sinkCount(final String sink) throws Exception {
        try (InputStream in = URI.create(sink + "/count").toURL().openStream()) {
            return Long.parseLong(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1).trim());
        }
    }

    private static long percentile(final long[] sorted, final double p) {
        return sorted[(int) Math.min(sorted.length - 1, Math.floor(sorted.length * p))];
    }

    private static final class Phase {
        private final Logger logger;
        private final String kind;
        private final int threadCount;
        private final int perThread;
        private final String word;
        private final CountDownLatch ready;
        private final CountDownLatch go = new CountDownLatch(1);
        private final CountDownLatch done;
        private final CountDownLatch hold = new CountDownLatch(1);
        private final List<Thread> threads = new ArrayList<>();
        private final long[][] latencies;

        Phase(final Logger logger, final String kind, final int threadCount, final int perThread, final String word) {
            this.logger = logger;
            this.kind = kind;
            this.threadCount = threadCount;
            this.perThread = perThread;
            this.word = word;
            this.ready = new CountDownLatch(threadCount);
            this.done = new CountDownLatch(threadCount);
            this.latencies = new long[threadCount][perThread];
        }

        void start() throws InterruptedException {
            final String format = word + " {} for customer {} took {} ms";
            for (int t = 0; t < threadCount; t++) {
                final int id = t;
                final Runnable task = () -> {
                    final long[] mine = latencies[id];
                    final Long boxedId = (long) id;
                    ThreadContext.put("requestId", "r-" + id);
                    ready.countDown();
                    try {
                        go.await();
                        for (int i = 0; i < perThread; i++) {
                            final long before = System.nanoTime();
                            logger.info(format, boxedId, "alice", i);
                            mine[i] = System.nanoTime() - before;
                        }
                        done.countDown();
                        hold.await();
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    ThreadContext.clearAll();
                };
                threads.add("virtual".equals(kind) ? Thread.ofVirtual().start(task) : Thread.ofPlatform().start(task));
            }
            ready.await();
        }

        void release() {
            go.countDown();
        }

        void awaitDone() throws InterruptedException {
            done.await();
        }

        long[] latencies() {
            final long[] all = new long[threadCount * perThread];
            for (int t = 0; t < threadCount; t++) {
                System.arraycopy(latencies[t], 0, all, t * perThread, perThread);
            }
            return all;
        }

        void finish() throws InterruptedException {
            hold.countDown();
            for (final Thread thread : threads) {
                thread.join();
            }
        }
    }
}
