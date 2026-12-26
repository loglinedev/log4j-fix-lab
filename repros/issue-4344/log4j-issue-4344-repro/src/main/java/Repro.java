import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Repro {
    public static void main(final String[] args) {
        final Logger logger = LogManager.getLogger(Repro.class);
        logger.info("Hello");
    }
}
