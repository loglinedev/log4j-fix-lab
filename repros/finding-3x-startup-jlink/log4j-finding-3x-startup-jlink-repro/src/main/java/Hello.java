import java.lang.management.ManagementFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Hello {
    public static void main(String[] args) {
        Logger logger = LogManager.getLogger(Hello.class);
        logger.info("hello {}", args.length);
        long up = System.currentTimeMillis() - ManagementFactory.getRuntimeMXBean().getStartTime();
        LogManager.shutdown();
        System.err.println("STARTUP_MS " + up);
    }
}
