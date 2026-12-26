import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Alloc {

    private static final Logger LOG = LogManager.getLogger("alloc");
    private static final String[] IDS = new String[1024];
    private static final List<String> BOTH = Arrays.asList("requestId", "user");

    public static void main(final String[] args) {
        final String mode = args[0];
        for (int i = 0; i < IDS.length; i++) {
            IDS[i] = "r-" + i;
        }
        final int warm = Integer.getInteger("warm", 30000);
        final int measured = Integer.getInteger("measured", 100000);
        loop(mode, warm);
        final ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        final long id = Thread.currentThread().getId();
        final long before = bean.getThreadAllocatedBytes(id);
        final long t0 = System.nanoTime();
        loop(mode, measured);
        final long nanos = System.nanoTime() - t0;
        final long bytes = bean.getThreadAllocatedBytes(id) - before;
        System.out.println(String.format(
                "alloc %s: %.1f B/request over %d requests, %d ns/request", mode, (double) bytes / measured, measured, nanos / measured));
        LogManager.shutdown();
    }

    private static void loop(final String mode, final int n) {
        for (int i = 0; i < n; i++) {
            final String id = IDS[i & 1023];
            switch (mode) {
                case "put-remove":
                    ThreadContext.put("requestId", id);
                    ThreadContext.remove("requestId");
                    break;
                case "put-log-remove":
                    ThreadContext.put("requestId", id);
                    LOG.info("request");
                    ThreadContext.remove("requestId");
                    break;
                case "put-log-remove-log":
                    ThreadContext.put("requestId", id);
                    LOG.info("request");
                    ThreadContext.remove("requestId");
                    LOG.info("done");
                    break;
                case "put2-log-removeAll":
                    ThreadContext.put("requestId", id);
                    ThreadContext.put("user", id);
                    LOG.info("request");
                    ThreadContext.removeAll(BOTH);
                    break;
                case "closeable-log":
                    try (CloseableThreadContext.Instance ignored = CloseableThreadContext.put("requestId", id)) {
                        LOG.info("request");
                    }
                    break;
                case "push-log-pop":
                    ThreadContext.push(id);
                    LOG.info("request");
                    ThreadContext.pop();
                    break;
                case "put-log-clear":
                    ThreadContext.put("requestId", id);
                    LOG.info("request");
                    ThreadContext.clearMap();
                    break;
                case "outer-put-log-remove":
                    if (i == 0) {
                        ThreadContext.put("app", "a");
                    }
                    ThreadContext.put("requestId", id);
                    LOG.info("request");
                    ThreadContext.remove("requestId");
                    break;
                default:
                    throw new IllegalArgumentException(mode);
            }
        }
    }
}
