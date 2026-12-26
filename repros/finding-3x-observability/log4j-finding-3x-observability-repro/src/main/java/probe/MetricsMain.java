package probe;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.binder.logging.Log4j2Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class MetricsMain {
    public static void main(String[] args) {
        Logger logger = LogManager.getLogger(MetricsMain.class);
        System.out.println("CORE=" + org.apache.logging.log4j.core.LoggerContext.class.getPackage().getImplementationVersion());
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        try {
            new Log4j2Metrics().bindTo(registry);
            System.out.println("BIND=ok");
        } catch (Throwable t) {
            System.out.println("BIND=FAILED " + t);
            t.printStackTrace(System.out);
        }
        try {
            logger.info("one");
            logger.error("two");
            logger.error("three");
        } catch (Throwable t) {
            System.out.println("LOG=FAILED " + t);
            t.printStackTrace(System.out);
        }
        for (Counter c : registry.find("log4j2.events").counters()) {
            System.out.println("COUNTER " + c.getId().getTag("level") + "=" + c.count());
        }
        System.out.println("METERS=" + registry.getMeters().size());
    }
}
