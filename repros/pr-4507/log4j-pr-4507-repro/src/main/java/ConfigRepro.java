import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.util.Supplier;

public class ConfigRepro {

    public static void main(final String[] args) {
        Status.listen();
        final Logger log = LogManager.getLogger("repro.Config");
        System.out.println("enableThreadlocals=" + System.getProperty("log4j2.enableThreadlocals", "(default)")
                + " logEventFactory="
                + ((LoggerContext) LogManager.getContext(false))
                        .getConfiguration()
                        .getLoggerConfig("repro.Config")
                        .getLogEventFactory()
                        .getClass()
                        .getSimpleName());

        step("1 info(\"hello\")");
        log.info("hello");
        step("2 info((String) null)");
        log.info((String) null);
        step("3 info((Message) null)");
        log.info((Message) null);
        step("4 info(Supplier returning null)");
        log.info((Supplier<?>) () -> null);
        step("5 atInfo().log((Message) null)");
        log.atInfo().log((Message) null);
        step("6 atInfo().withLocation().log((Message) null)");
        log.atInfo().withLocation().log((Message) null);
        step("7 LoggerConfig.log(event built without a message)");
        ((LoggerContext) LogManager.getContext(false))
                .getConfiguration()
                .getLoggerConfig("repro.Config")
                .log(Log4jLogEvent.newBuilder()
                        .setLoggerName("repro.Config")
                        .setLoggerFqcn(ConfigRepro.class.getName())
                        .setLevel(Level.INFO)
                        .build());
        step("8 info(\"previous-message-text\")");
        log.info("previous-message-text");
        step("9 info((Message) null) right after step 8");
        log.info((Message) null);
        step("10 info(text that looks like lookups)");
        log.info("${java:version} ${event:Logger} ${Message}");
        ThreadContext.clearAll();
        LogManager.shutdown();
        System.out.println("'Resolver failed to lookup event:Message' logged "
                + Status.count("Resolver failed to lookup event:Message") + " time(s)");
        Status.print("status");
    }

    private static void step(final String name) {
        ThreadContext.put("step", name);
    }
}
