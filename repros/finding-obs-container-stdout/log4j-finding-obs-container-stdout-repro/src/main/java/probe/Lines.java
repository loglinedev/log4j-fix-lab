package probe;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Lines {
    public static void main(String[] args) {
        Logger logger = LogManager.getLogger("probe.Orders");
        logger.error("payment failed", new IllegalStateException("card declined", new RuntimeException("gateway timeout")));
        LogManager.shutdown();
    }
}
