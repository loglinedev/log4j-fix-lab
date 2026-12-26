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

        final CountingAppender registered = new CountingAppender("Dup");
        registered.start();
        config.addAppender(registered);
        final CountingAppender given = new CountingAppender("Dup");
        given.start();
        final Logger logger = context.getLogger("issue3155.dup");
        config.addLoggerAppender(logger, given);
        final boolean attachedIsRegistered = logger.getAppenders().get("Dup") == config.getAppender("Dup");
        System.out.println((attachedIsRegistered ? "PASS" : "FAIL")
                + " point 1: the appender attached to the logger is the one the configuration holds under that name"
                + " observed=" + (attachedIsRegistered ? "same instance" : "an instance the configuration does not hold"));

        final Filter filter = ThresholdFilter.createFilter(Level.ERROR, Filter.Result.ACCEPT, Filter.Result.DENY);
        check("side note 1: addLoggerFilter(null, filter) returns", () -> config.addLoggerFilter(null, filter));
        check("side note 1: setLoggerAdditive(null, false) returns", () -> config.setLoggerAdditive(null, false));
        context.stop();
    }

    private static void check(final String name, final Runnable action) {
        try {
            action.run();
            System.out.println("PASS " + name + " observed=returned");
        } catch (final RuntimeException e) {
            System.out.println("FAIL " + name + " observed=" + e.getClass().getName());
        }
    }
}
