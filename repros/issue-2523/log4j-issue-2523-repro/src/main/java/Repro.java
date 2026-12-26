import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Repro {

    private static final Logger LOG = LogManager.getLogger(Repro.class);

    public static void main(final String[] args) throws Exception {
        final Field mapField = ThreadContext.class.getDeclaredField("contextMap");
        mapField.setAccessible(true);
        final Object map = mapField.get(null);
        final ThreadLocal<?> local = Peek.threadLocalOf(map);
        System.out.println("thread context map: " + map.getClass().getName());
        final ExecutorService pool = Executors.newSingleThreadExecutor();
        final String state = pool.submit(() -> {
                    ThreadContext.put("key", "value");
                    try {
                        LOG.info("work");
                    } finally {
                        ThreadContext.remove("key");
                    }
                    return local == null
                            ? "the map has no ThreadLocal field"
                            : Peek.entryFor(Thread.currentThread(), local);
                })
                .get();
        System.out.println("after put, try, finally remove on a pooled thread, ThreadContext.isEmpty() not yet called: "
                + "ThreadLocal entry " + state);
        final String later = pool.submit(() -> {
                    final boolean empty = ThreadContext.isEmpty();
                    return "isEmpty=" + empty + ", ThreadLocal entry "
                            + (local == null ? "n/a" : Peek.entryFor(Thread.currentThread(), local));
                })
                .get();
        System.out.println("next task on the same thread: " + later);
        pool.shutdown();
        LogManager.shutdown();
        System.out.println("log file: " + Files.readAllLines(Paths.get(System.getProperty("out.file"))));
    }
}
