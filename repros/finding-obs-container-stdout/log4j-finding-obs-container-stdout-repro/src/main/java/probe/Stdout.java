package probe;

import java.lang.management.ManagementFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Stdout {
    public static void main(String[] args) {
        int warmUp = Integer.parseInt(args[0]);
        int events = Integer.parseInt(args[1]);
        Logger logger = LogManager.getLogger("probe.Orders");
        ThreadContext.put("user", "alice");
        for (int i = 0; i < warmUp; i++) {
            logger.info("order {} for customer {}", "A-42", "alice");
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);
        long start = System.nanoTime();
        for (int i = 0; i < events; i++) {
            logger.info("order {} for customer {}", "A-42", "alice");
        }
        long nanos = System.nanoTime() - start;
        long bytes = threads.getThreadAllocatedBytes(id) - before;
        LogManager.shutdown();
        System.err.println("RESULT events_per_ms=" + (events * 1_000_000L / nanos) + " ns_per_event=" + (nanos / events) + " bytes_per_event=" + (bytes / events));
    }
}
