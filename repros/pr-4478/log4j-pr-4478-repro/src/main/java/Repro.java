import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.filter.CompositeFilter;

public final class Repro {

    private static final String[][] EVENTS = {
        {"alice", "DEBUG"}, {"bob", "DEBUG"}, {"bob", "INFO"}, {"unknown", "INFO"}, {"unknown", "ERROR"}
    };

    public static void main(final String[] args) {
        final String scenario = args[0];
        final String dir = args[1];
        System.setProperty(
                "log4j2.configurationFile",
                dir + "/" + scenario + "-base.xml," + dir + "/" + scenario + "-override.xml");
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration configuration = context.getConfiguration();
        System.out.println("configuration class : " + configuration.getClass().getSimpleName());
        System.out.println("configuration filter: " + describe(configuration.getFilter()));
        System.out.println("logger 'app' filter : "
                + describe(configuration.getLoggerConfig("app").getFilter()));
        final Logger logger = LogManager.getLogger("app");
        for (final String[] event : EVENTS) {
            ThreadContext.put("loginId", event[0]);
            logger.log(Level.getLevel(event[1]), "event");
        }
        ThreadContext.clearAll();
        LogManager.shutdown();
    }

    private static String describe(final Filter filter) {
        if (filter == null) {
            return "none";
        }
        if (filter instanceof CompositeFilter) {
            final StringBuilder sb = new StringBuilder("Filters[");
            final Filter[] filters = ((CompositeFilter) filter).getFiltersArray();
            for (int i = 0; i < filters.length; i++) {
                sb.append(i == 0 ? "" : " | ").append(describe(filters[i]));
            }
            return sb.append(']').toString();
        }
        return filter.getClass().getSimpleName() + "(" + filter + ")";
    }
}
