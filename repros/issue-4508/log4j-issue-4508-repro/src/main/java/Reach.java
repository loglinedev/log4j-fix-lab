import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Reach {
    public static void main(final String[] args) {
        final String sequence = args[0];
        final int first = Integer.parseInt(args[1]);
        final int second = Integer.parseInt(args[2]);
        final Logger logger = LogManager.getLogger(Reach.class);
        for (int i = 0; i < first; i++) {
            logger.error("First");
        }
        ThreadContext.put("a", "1");
        ThreadContext.put("b", "2");
        ThreadContext.put("c", "3");
        ThreadContext.put("d", "4");
        if (sequence.equals("shrink")) {
            ThreadContext.put("e", "5");
            ThreadContext.remove("e");
        }
        for (int i = 0; i < second; i++) {
            logger.error("Second");
        }
        ThreadContext.clearMap();
        LogManager.shutdown();
    }
}
