package probe;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Main {
    public static void main(String[] args) {
        int events = Integer.parseInt(args[0]);
        Logger logger = LogManager.getLogger(Main.class);
        for (int i = 0; i < 200_000; i++) {
            logger.info("warm");
        }
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long a0 = bean.getThreadAllocatedBytes(id);
        long t0 = System.nanoTime();
        for (int i = 0; i < events; i++) {
            logger.info("message");
        }
        long ns = System.nanoTime() - t0;
        long bytes = bean.getThreadAllocatedBytes(id) - a0;
        System.out.println("B_PER_EVENT " + bytes / events + " NS_PER_EVENT " + ns / events);
        LogManager.shutdown();
    }
}
