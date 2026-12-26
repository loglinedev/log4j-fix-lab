import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Workout {
    private static final CountingErr ERR = new CountingErr();

    public static void main(final String[] args) throws Exception {
        final PrintStream realErr = System.err;
        System.setErr(new PrintStream(ERR, true, "UTF-8"));
        final String scenario = args[0];
        final Logger logger = LogManager.getLogger("workout");
        final int phase1;
        final int phase2;
        if (scenario.equals("provider")) {
            phase1 = 1;
            phase2 = 1000;
        } else if (scenario.equals("async-props") || scenario.equals("sync-props")) {
            phase1 = 256;
            phase2 = 256;
        } else if (scenario.equals("alloc")) {
            alloc(logger, args[1]);
            return;
        } else {
            throw new IllegalArgumentException(scenario);
        }
        for (int i = 0; i < phase1; i++) {
            logger.info("empty-context");
        }
        fill();
        for (int i = 0; i < phase2; i++) {
            logger.info("four-entries");
        }
        ThreadContext.clearMap();
        LogManager.shutdown();
        final List<String> lines = Files.readAllLines(Paths.get(System.getProperty("out.file")), StandardCharsets.UTF_8);
        long first = 0;
        long second = 0;
        for (final String line : lines) {
            if (line.startsWith("empty-context")) {
                first++;
            } else if (line.startsWith("four-entries")) {
                second++;
            }
        }
        System.out.println(scenario + ": empty-context delivered " + first + " of " + phase1 + ", four-entries delivered "
                + second + " of " + phase2);
        System.out.println("last line: " + (lines.isEmpty() ? "(none)" : lines.get(lines.size() - 1)));
        System.out.println("stderr: " + ERR.total() + " bytes, ArrayIndexOutOfBoundsException mentioned "
                + ERR.mentions() + " times");
        final String head = ERR.head();
        System.out.println("stderr, first 900 chars: " + head.substring(0, Math.min(900, head.length())));
        System.out.println((second == phase2 && first == phase1) ? "PASS" : "FAIL");
        realErr.flush();
    }

    private static void fill() {
        ThreadContext.put("a", "1");
        ThreadContext.put("b", "2");
        ThreadContext.put("c", "3");
        ThreadContext.put("d", "4");
    }

    private static void alloc(final Logger logger, final String order) throws Exception {
        final com.sun.management.ThreadMXBean bean =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        final long id = Thread.currentThread().getId();
        if (order.equals("empty-first")) {
            logger.info("empty-context");
        }
        fill();
        final int warmup = 30000;
        final int measured = 100000;
        for (int i = 0; i < warmup; i++) {
            logger.info("four-entries");
        }
        final long before = bean.getThreadAllocatedBytes(id);
        for (int i = 0; i < measured; i++) {
            logger.info("four-entries");
        }
        final long after = bean.getThreadAllocatedBytes(id);
        ThreadContext.clearMap();
        LogManager.shutdown();
        final long lines = Files.lines(Paths.get(System.getProperty("out.file"))).count();
        System.out.printf(
                "alloc %s extra=%s: %.1f B/event over %d events, delivered %d of %d, AIOOBE mentions %d%n",
                order,
                System.getProperty("extra.entries", "3"),
                (after - before) / (double) measured,
                measured,
                lines,
                warmup + measured + (order.equals("empty-first") ? 1 : 0),
                ERR.mentions());
    }
}
