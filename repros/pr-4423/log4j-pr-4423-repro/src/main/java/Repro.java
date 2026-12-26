import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.filter.ThresholdFilter;

public final class Repro {
    public static void main(final String[] args) {
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration config = context.getConfiguration();

        System.out.println("== 1. a second appender instance under a name already registered");
        final CountingAppender registered = new CountingAppender("Dup");
        registered.start();
        config.addAppender(registered);
        final CountingAppender given = new CountingAppender("Dup");
        given.start();
        final Logger dup = context.getLogger("repro.dup");
        dup.setAdditive(false);
        dup.addAppender(given);
        dup.info("one event");
        System.out.println("events: registered=" + registered.events() + " given=" + given.events());
        System.out.println("config.getAppender(\"Dup\") is the registered one: " + (config.getAppender("Dup") == registered));
        System.out.println("logger appender is: "
                + (dup.getAppenders().get("Dup") == given ? "given" : dup.getAppenders().get("Dup") == registered ? "registered" : "other"));

        System.out.println("== 2. a first appender instance under a new name");
        final CountingAppender fresh = new CountingAppender("Fresh");
        fresh.start();
        final Logger freshLogger = context.getLogger("repro.fresh");
        freshLogger.setAdditive(false);
        freshLogger.addAppender(fresh);
        freshLogger.info("one event");
        System.out.println("events: fresh=" + fresh.events() + " registered in the configuration: "
                + (config.getAppender("Fresh") == fresh));

        System.out.println("== 3. null arguments");
        final Filter filter = ThresholdFilter.createFilter(Level.ERROR, Filter.Result.ACCEPT, Filter.Result.DENY);
        attempt("addLoggerFilter(null, filter)", () -> config.addLoggerFilter(null, filter));
        attempt("addLoggerFilter(logger, null)", () -> config.addLoggerFilter(context.getLogger("repro.nullfilter"), null));
        attempt("setLoggerAdditive(null, false)", () -> config.setLoggerAdditive(null, false));
        attempt("addLoggerAppender(null, appender)", () -> config.addLoggerAppender(null, fresh));

        System.out.println("== 4. two filters on a logger with no LoggerConfig of its own");
        final int before = config.getLoggers().size();
        final Logger filtered = context.getLogger("repro.filtered");
        filtered.addFilter(filter);
        filtered.addFilter(ThresholdFilter.createFilter(Level.WARN, Filter.Result.ACCEPT, Filter.Result.DENY));
        System.out.println("LoggerConfigs added=" + (config.getLoggers().size() - before) + " filterCount=" + filtered.filterCount());

        System.out.println("== 5. additivity on a logger with no LoggerConfig of its own");
        final Logger additive = context.getLogger("repro.additive");
        additive.setAdditive(false);
        additive.info("must not reach the console");
        System.out.println("isAdditive=" + additive.isAdditive());

        System.out.println("== 6. after the context stops");
        context.stop();
        System.out.println("stopped: registered=" + registered.isStopped() + " given=" + given.isStopped() + " fresh=" + fresh.isStopped());
    }

    private static void attempt(final String name, final Runnable action) {
        try {
            action.run();
            System.out.println(name + " -> returned");
        } catch (final RuntimeException e) {
            System.out.println(name + " -> " + e.getClass().getName());
        }
    }
}
