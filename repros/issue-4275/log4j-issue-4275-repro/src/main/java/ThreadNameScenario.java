import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class ThreadNameScenario {
    public static void main(final String[] args) throws Exception {
        final Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(30_000);
            } catch (final InterruptedException e) {
                return;
            }
            System.out.println("FAIL watchdog: still running after 30 s");
            Runtime.getRuntime().halt(3);
        });
        watchdog.setDaemon(true);
        watchdog.start();

        final String out = System.getProperty("out");
        final boolean cached = "CACHED".equals(System.getProperty("log4j2.asyncLoggerThreadNameStrategy"));
        final Logger logger = LogManager.getLogger("scenario");
        if (Boolean.getBoolean("scenario.vararg")) {
            ((org.apache.logging.log4j.core.async.AsyncLoggerContext) LogManager.getContext(false)).setUseThreadLocals(false);
        }
        System.out.println("logger=" + logger.getClass().getName() + " context="
                + LogManager.getContext(false).getClass().getSimpleName());

        final ExecutorService executor = Executors.newSingleThreadExecutor();
        final String[] original = new String[1];
        final long[] ids = new long[3];
        executor.submit(() -> {
            original[0] = Thread.currentThread().getName();
            ids[0] = Thread.currentThread().getId();
            Thread.currentThread().setName("task-A");
            logger.info("event 1 logged while the thread is named task-A");
        }).get(10, TimeUnit.SECONDS);
        executor.submit(() -> {
            ids[1] = Thread.currentThread().getId();
            Thread.currentThread().setName("task-B");
            Thread.currentThread().setPriority(Thread.MAX_PRIORITY);
            logger.info("event 2 logged while the thread is named task-B");
        }).get(10, TimeUnit.SECONDS);
        executor.submit(() -> {
            ids[2] = Thread.currentThread().getId();
            Thread.currentThread().setPriority(Thread.NORM_PRIORITY);
            Thread.currentThread().setName(original[0]);
            logger.info("event 3 logged after the original name was restored");
        }).get(10, TimeUnit.SECONDS);
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
        LogManager.shutdown();

        System.out.println("same worker thread for all three events: " + (ids[0] == ids[1] && ids[1] == ids[2]));
        final String[] names = {"task-A", "task-B", original[0]};
        final int[] priorities = {Thread.NORM_PRIORITY, Thread.MAX_PRIORITY, Thread.NORM_PRIORITY};
        final List<String> lines = Files.readAllLines(Paths.get(out), StandardCharsets.UTF_8);
        if (lines.size() != 3) {
            System.out.println("FAIL expected 3 lines in " + out + ", found " + lines.size());
        }
        for (int i = 0; i < lines.size() && i < 3; i++) {
            final String[] parts = lines.get(i).split("\\|", 3);
            final String expectedName = cached ? names[0] : names[i];
            final boolean nameOk = parts[0].equals(expectedName);
            final boolean priorityOk = parts[1].equals(String.valueOf(priorities[i]));
            System.out.println((nameOk ? "PASS" : "FAIL") + " event " + (i + 1) + " %t: expected " + expectedName
                    + (cached ? " (CACHED keeps the first name)" : "") + ", observed " + parts[0] + "; %tp expected "
                    + priorities[i] + ", observed " + parts[1] + (priorityOk ? "" : " (stale)"));
        }
        System.exit(0);
    }
}
