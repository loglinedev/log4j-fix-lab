import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class VT {
    static long usedAfterGc() throws Exception {
        for (int i = 0; i < 4; i++) {
            System.gc();
            Thread.sleep(200);
        }
        Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory();
    }

    public static void main(String[] args) throws Exception {
        int threads = Integer.parseInt(args[0]);
        int logs = Integer.parseInt(args[1]);
        boolean hold = args.length > 2 && args[2].equals("hold");
        boolean nolog = args.length > 3 && args[3].equals("nolog");
        Logger logger = LogManager.getLogger(VT.class);
        logger.info("warmup {}", 1);
        long before = usedAfterGc();
        CountDownLatch logged = new CountDownLatch(threads);
        CountDownLatch release = new CountDownLatch(1);
        List<Thread> list = new ArrayList<>(threads);
        long t0 = System.nanoTime();
        for (int i = 0; i < threads; i++) {
            final int id = i;
            list.add(Thread.ofVirtual().name("vt-" + i).start(() -> {
                if (!nolog) {
                    ThreadContext.put("req", "r" + id);
                    for (int j = 0; j < logs; j++) {
                        logger.info("message {} from {}", j, id);
                    }
                }
                logged.countDown();
                if (hold) {
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }));
        }
        logged.await();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.err.println("ELAPSED_MS " + ms);
        if (hold) {
            long after = usedAfterGc();
            System.err.println("HEAP_BEFORE_MB " + before / (1 << 20) + " HEAP_AFTER_MB " + after / (1 << 20)
                    + " BYTES_PER_THREAD " + (after - before) / threads);
        }
        release.countDown();
        for (Thread t : list) {
            t.join();
        }
        LogManager.shutdown();
    }
}
