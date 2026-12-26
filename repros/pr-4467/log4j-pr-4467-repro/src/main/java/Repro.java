import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.async.RingBufferLogEventTranslator;

public class Repro {

    public static void main(final String[] args) throws Exception {
        final Method method = RingBufferLogEventTranslator.class.getMethod("updateThreadValues");
        System.out.println("deprecated-annotation=" + method.isAnnotationPresent(Deprecated.class));
        new RingBufferLogEventTranslator().updateThreadValues();
        System.out.println("direct-call=ok");
        final Logger logger = LogManager.getLogger(Repro.class);
        System.out.println("logger-class=" + logger.getClass().getSimpleName());
        final ExecutorService pool = Executors.newSingleThreadExecutor();
        final String[] tasks = {"task-A", "task-B"};
        final int[] priorities = {Thread.NORM_PRIORITY, Thread.MAX_PRIORITY};
        for (int i = 0; i < tasks.length; i++) {
            final String task = tasks[i];
            final int priority = priorities[i];
            pool.submit(() -> {
                        Thread.currentThread().setName(task);
                        Thread.currentThread().setPriority(priority);
                        logger.info("from {} at priority {}", task, priority);
                    })
                    .get();
        }
        pool.shutdown();
        LogManager.shutdown();
    }
}
