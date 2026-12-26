import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.binder.logging.Log4j2Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;

public class MicrometerRepro {
    public static void main(final String[] args) throws Exception {
        final Logger logger = LogManager.getLogger("workout");
        final Logger child = LogManager.getLogger("workout.child");
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        System.out.println("CHECK core jar=" + new File(LoggerContext.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getName());
        System.out.println("CHECK configuration at start=" + describe(context.getConfiguration()));
        final SimpleMeterRegistry registry = new SimpleMeterRegistry();
        final Log4j2Metrics metrics = new Log4j2Metrics();
        try {
            metrics.bindTo(registry);
            System.out.println("CHECK Log4j2Metrics.bindTo=ok");
        } catch (final Throwable t) {
            System.out.println("CHECK Log4j2Metrics.bindTo=" + t);
        }
        final List<String> events = new ArrayList<>();
        try {
            Direct.register(context, events);
            System.out.println("CHECK addPropertyChangeListener=ok");
        } catch (final Throwable t) {
            System.out.println("CHECK addPropertyChangeListener=" + t);
        }
        logger.info("a1");
        logger.warn("a2");
        logger.error("a3");
        child.debug("a4");
        System.out.println("CHECK counters before reconfiguration=" + counters(registry));
        context.setConfigLocation(new File(args[0]).toURI());
        System.out.println("CHECK configuration after reconfiguration=" + describe(context.getConfiguration()));
        logger.info("b1");
        logger.info("b2");
        logger.warn("b3");
        child.debug("b4");
        System.out.println("CHECK counters after reconfiguration=" + counters(registry));
        System.out.println("CHECK events=" + events);
        LogManager.shutdown();
    }

    static String describe(final Configuration configuration) {
        return configuration.getClass().getSimpleName() + "[" + configuration.getName() + "]";
    }

    private static String counters(final SimpleMeterRegistry registry) {
        final StringBuilder out = new StringBuilder();
        for (final String level : new String[] {"debug", "info", "warn", "error"}) {
            final Counter counter = registry.find("log4j2.events").tag("level", level).counter();
            out.append(level).append('=').append(counter == null ? "none" : String.valueOf((long) counter.count())).append(' ');
        }
        return out.toString().trim();
    }

    static final class Direct {
        static void register(final LoggerContext context, final List<String> events) {
            context.addPropertyChangeListener(event -> events.add(event.getPropertyName() + ":"
                    + describe((Configuration) event.getOldValue()) + "->" + describe((Configuration) event.getNewValue())));
        }
    }
}
