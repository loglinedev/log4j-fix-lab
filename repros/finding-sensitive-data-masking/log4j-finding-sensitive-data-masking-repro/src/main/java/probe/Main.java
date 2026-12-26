package probe;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.message.StringMapMessage;

public final class Main {

    private static final String[] PLACES = {
        "message text", "message parameter", "thread context", "exception message", "map message field"
    };

    public static void main(final String[] args) throws Exception {
        final String config = args[0];
        final String mode = args[1];
        final Path out = Path.of(System.getProperty("bench.out"), "app.log");
        Files.deleteIfExists(out);
        System.setProperty("log4j2.configurationFile", "cfg/" + config + ".xml");
        final Logger logger = LogManager.getLogger("app");
        if ("bench".equals(mode)) {
            final com.sun.management.ThreadMXBean threads =
                    (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            final int events = Integer.parseInt(args[2]);
            for (int i = 0; i < 50_000; i++) {
                logger.info("user {} signed in from {} with token={}", i, "10.0.0.7", "tok-" + i);
            }
            final long before = threads.getCurrentThreadAllocatedBytes();
            final long t0 = System.nanoTime();
            for (int i = 0; i < events; i++) {
                logger.info("user {} signed in from {} with token={}", i, "10.0.0.7", "tok-" + i);
            }
            final long elapsed = System.nanoTime() - t0;
            final long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            LogManager.shutdown();
            System.out.printf(
                    Locale.ROOT, "%s\tbench\t%.0f\t%.0f%n", config, allocated / (double) events, elapsed / 1e6);
            return;
        }
        logger.info("login ok password=SECRET1 for alice");
        logger.info("calling api with {}", "token=SECRET2");
        ThreadContext.put("apiKey", "SECRET3");
        logger.info("request handled");
        ThreadContext.clearAll();
        logger.error("payment failed", new IllegalStateException("declined card=SECRET4"));
        logger.info(new StringMapMessage().with("user", "alice").with("password", "SECRET5"));
        LogManager.shutdown();
        final String text = Files.readString(out);
        final StringBuilder line = new StringBuilder(config).append("\tleak");
        for (int i = 0; i < PLACES.length; i++) {
            line.append('\t').append(text.contains("SECRET" + (i + 1)) ? "LEAKED" : "masked");
        }
        System.out.println(line);
    }
}
