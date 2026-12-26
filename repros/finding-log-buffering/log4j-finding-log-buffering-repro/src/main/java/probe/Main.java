package probe;

import java.io.BufferedReader;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public final class Main {

    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    public static void main(final String[] args) throws Exception {
        final String mode = args[0];
        final int requests = Integer.parseInt(args[1]);
        final int failEvery = Integer.parseInt(args[2]);
        final Path result = Path.of(args[3]);
        final boolean virtual = args.length > 4 && "virtual".equals(args[4]);
        final int threadCount = 8;
        final Path logFile = Path.of(System.getProperty("bench.out"), "app.log");
        Files.deleteIfExists(logFile);
        System.setProperty("log4j2.configurationFile", "cfg/" + mode + ".xml");
        System.setProperty("log4j.configuration.location", "cfg/" + mode + ".xml");
        final Logger logger = LogManager.getLogger("orders");

        run(logger, threadCount, 40_000, failEvery, "w", virtual);
        final long allocBefore = THREADS.getTotalThreadAllocatedBytes();
        final long t0 = System.nanoTime();
        run(logger, threadCount, requests, failEvery, "r", virtual);
        final long elapsed = System.nanoTime() - t0;
        final long alloc = THREADS.getTotalThreadAllocatedBytes() - allocBefore;
        LogManager.shutdown();

        long lines = 0;
        long bytes = 0;
        final Map<String, Integer> perRequest = new HashMap<>();
        try (BufferedReader reader = Files.newBufferedReader(logFile, StandardCharsets.ISO_8859_1)) {
            String line;
            while ((line = reader.readLine()) != null) {
                final int at = line.indexOf(" r-");
                if (at < 0) {
                    continue;
                }
                lines++;
                bytes += line.length() + 1;
                final String id = line.substring(at + 1, line.indexOf(' ', at + 1));
                perRequest.merge(id, 1, Integer::sum);
            }
        }
        final int failed = requests / failEvery;
        int failedWithFullTrail = 0;
        int failedWithErrorOnly = 0;
        for (int i = 0; i < requests; i++) {
            if (i % failEvery == failEvery - 1) {
                final int count = perRequest.getOrDefault("r-" + i, 0);
                if (count == 10) {
                    failedWithFullTrail++;
                } else if (count >= 1) {
                    failedWithErrorOnly++;
                }
            }
        }
        Files.writeString(
                result,
                String.format(
                        Locale.ROOT,
                        "%s\t%d\t%d\t%d\t%d\t%d\t%d\t%.0f\t%.0f%n",
                        mode + (virtual ? " (virtual thread per request)" : ""),
                        requests,
                        failed,
                        failedWithFullTrail,
                        failedWithErrorOnly,
                        lines,
                        bytes,
                        elapsed / 1e6,
                        alloc / (double) requests));
        System.exit(0);
    }

    private static void run(
            final Logger logger,
            final int threadCount,
            final int requests,
            final int failEvery,
            final String prefix,
            final boolean virtual)
            throws InterruptedException {
        final CountDownLatch done = new CountDownLatch(threadCount);
        for (int t = 0; t < threadCount; t++) {
            final int offset = t;
            Thread.ofPlatform().start(() -> {
                for (int i = offset; i < requests; i += threadCount) {
                    final int id = i;
                    if (virtual) {
                        try {
                            Thread.ofVirtual()
                                    .start(() -> request(logger, id, failEvery, prefix))
                                    .join();
                        } catch (final InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    } else {
                        request(logger, id, failEvery, prefix);
                    }
                }
                done.countDown();
            });
        }
        done.await();
    }

    private static void request(final Logger logger, final int i, final int failEvery, final String prefix) {
        ThreadContext.put("requestId", prefix + "-" + i);
        try {
            logger.info("order {} received", i);
            for (int step = 0; step < 8; step++) {
                logger.debug("order {} step {} value {}", i, step, i * 31L + step);
            }
            if (i % failEvery == failEvery - 1) {
                logger.error("order {} failed: payment declined", i);
            } else {
                logger.info("order {} done", i);
            }
        } finally {
            RequestBufferAppender.endRequest();
            ThreadContext.remove("requestId");
        }
    }
}
