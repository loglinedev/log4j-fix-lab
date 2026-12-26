import java.io.BufferedWriter;
import java.io.FileWriter;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import javax.management.ObjectName;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Breakdown {
    static long usedAfterGc() throws Exception {
        for (int i = 0; i < 4; i++) {
            System.gc();
            Thread.sleep(200);
        }
        Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory();
    }

    static String histogram(int lines) throws Exception {
        String all = (String) ManagementFactory.getPlatformMBeanServer()
                .invoke(
                        new ObjectName("com.sun.management:type=DiagnosticCommand"),
                        "gcClassHistogram",
                        new Object[] {new String[0]},
                        new String[] {String[].class.getName()});
        StringBuilder sb = new StringBuilder();
        String[] split = all.split("\n");
        for (int i = 0; i < Math.min(lines, split.length); i++) {
            sb.append(split[i]).append('\n');
        }
        return sb.toString();
    }

    public static void main(String[] args) throws Exception {
        int threads = Integer.parseInt(args[0]);
        String mode = args[1];
        Logger logger = LogManager.getLogger(Breakdown.class);
        logger.info("warmup {}", 1);
        BufferedWriter plain = new BufferedWriter(new FileWriter(System.getProperty("out") + "/plain.log"));
        long before = usedAfterGc();
        CountDownLatch done = new CountDownLatch(threads);
        CountDownLatch release = new CountDownLatch(1);
        List<Thread> list = new ArrayList<>(threads);
        for (int i = 0; i < threads; i++) {
            final int id = i;
            list.add(Thread.ofVirtual().name("vt-" + i).start(() -> {
                try {
                    switch (mode) {
                        case "nolog":
                            break;
                        case "ctx":
                            ThreadContext.put("req", "r" + id);
                            break;
                        case "log":
                            logger.info("message {} from {}", 0, id);
                            break;
                        case "both":
                            ThreadContext.put("req", "r" + id);
                            logger.info("message {} from {}", 0, id);
                            break;
                        case "plain":
                            String line = String.format("%s INFO [%s] r%d Breakdown - message %d from %d%n",
                                    java.time.Instant.now(), Thread.currentThread().getName(), id, 0, id);
                            synchronized (plain) {
                                plain.write(line);
                            }
                            break;
                        default:
                            throw new IllegalArgumentException(mode);
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                done.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        }
        done.await();
        long after = usedAfterGc();
        System.err.println("MODE " + mode + " HEAP_AFTER_MB " + after / (1 << 20) + " BYTES_PER_THREAD "
                + (after - before) / threads);
        if (args.length > 2) {
            System.err.println(histogram(Integer.parseInt(args[2])));
        }
        release.countDown();
        for (Thread t : list) {
            t.join();
        }
        plain.close();
        LogManager.shutdown();
    }
}
