package probe;

import java.lang.management.ManagementFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Alloc {
    public static void main(String[] args) {
        Logger logger = LogManager.getLogger("probe.Orders");
        ThreadContext.put("user", "alice");
        ThreadContext.put("tenant.id", "t-7");
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        for (int i = 0; i < 100_000; i++) {
            logger.info("order {} for customer {}", "A-42", "alice");
        }
        int events = 200_000;
        long before = threads.getThreadAllocatedBytes(id);
        long start = System.nanoTime();
        for (int i = 0; i < events; i++) {
            logger.info("order {} for customer {}", "A-42", "alice");
        }
        long nanos = System.nanoTime() - start;
        long bytes = threads.getThreadAllocatedBytes(id) - before;
        System.out.println("ALLOC " + args[0] + " bytes/event=" + (bytes / events) + " ns/event=" + (nanos / events));
        LogManager.shutdown();
    }
}
