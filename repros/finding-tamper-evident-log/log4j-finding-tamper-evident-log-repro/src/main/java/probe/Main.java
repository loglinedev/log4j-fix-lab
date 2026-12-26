package probe;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import javax.crypto.Mac;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Main {

    public static void main(final String[] args) throws Exception {
        final String config = args[0];
        final int events = Integer.parseInt(args[1]);
        final Path out = Path.of(System.getProperty("bench.out"), "app.log");
        Files.deleteIfExists(out);
        System.setProperty("log4j2.configurationFile", "cfg/" + config + ".xml");
        final Logger logger = LogManager.getLogger("app");
        final com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        run(logger, 80_000);
        final long before = threads.getTotalThreadAllocatedBytes();
        final long t0 = System.nanoTime();
        run(logger, events);
        final long elapsed = System.nanoTime() - t0;
        final long allocated = threads.getTotalThreadAllocatedBytes() - before;
        LogManager.shutdown();
        final StringBuilder line = new StringBuilder(String.format(
                Locale.ROOT, "%s\t%d\t%.0f\t%.0f", config, events, allocated / (double) events, elapsed / 1e6));
        if (config.startsWith("chained")) {
            final List<String> lines = new ArrayList<>(Files.readAllLines(out, StandardCharsets.UTF_8));
            line.append('\t').append(lines.size() == events + 80_000 ? "all" : "MISSING " + (events + 80_000 - lines.size()));
            line.append('\t').append(verify(lines));
            final List<String> edited = new ArrayList<>(lines);
            final int at = lines.size() / 2;
            edited.set(at, edited.get(at).replace("user", "USER"));
            line.append('\t').append(at + 1).append('\t').append(verify(edited));
            final List<String> deleted = new ArrayList<>(lines);
            deleted.remove(at);
            line.append('\t').append(verify(deleted));
            line.append('\t').append(verify(lines.subList(0, lines.size() - 1000)));
        }
        System.out.println(line);
    }

    private static void run(final Logger logger, final int events) throws InterruptedException {
        final int threadCount = 8;
        final CountDownLatch done = new CountDownLatch(threadCount);
        for (int t = 0; t < threadCount; t++) {
            final int offset = t;
            Thread.ofPlatform().start(() -> {
                for (int i = offset; i < events; i += threadCount) {
                    logger.info("user {} changed setting {} to {}", i, "retention", i % 90);
                }
                done.countDown();
            });
        }
        done.await();
    }

    private static String verify(final List<String> lines) throws Exception {
        final Mac mac = ChainedFileAppender.newMac("demo-key".getBytes(StandardCharsets.UTF_8));
        byte[] previous = new byte[32];
        for (int i = 0; i < lines.size(); i++) {
            final String line = lines.get(i);
            final int at = line.lastIndexOf(" #");
            if (at < 0) {
                return "broken at line " + (i + 1);
            }
            mac.update(previous);
            mac.update(line.substring(0, at).getBytes(StandardCharsets.UTF_8));
            previous = mac.doFinal();
            if (!HexFormat.of().formatHex(previous).equals(line.substring(at + 2))) {
                return "broken at line " + (i + 1);
            }
        }
        return "intact";
    }
}
