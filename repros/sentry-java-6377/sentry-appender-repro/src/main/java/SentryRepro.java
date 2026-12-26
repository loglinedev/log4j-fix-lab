import io.sentry.Sentry;
import io.sentry.SentryOptions;
import java.io.StringWriter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.MessageFormatMessage;
import org.apache.logging.log4j.message.ObjectMessage;
import org.apache.logging.log4j.message.StringMapMessage;
import org.apache.logging.log4j.message.StructuredDataMessage;

public class SentryRepro {

  static String label = "";
  static SentryOptions sentryOptions;

  static String json(Object value) {
    try {
      StringWriter writer = new StringWriter();
      sentryOptions.getSerializer().serialize(value, writer);
      return writer.toString();
    } catch (java.io.IOException e) {
      return "serialize failed: " + e;
    }
  }

  public static void main(String[] args) {
    Sentry.init(
        options -> {
          sentryOptions = options;
          options.setDsn("https://key@localhost:1/1");
          options.getLogs().setEnabled(true);
          options.setBeforeSend(
              (event, hint) -> {
                System.out.println("  event.message = " + json(event.getMessage()));
                return null;
              });
          options
              .getLogs()
              .setBeforeSend(
                  event -> {
                    System.out.println(
                        "  log.body      = \""
                            + event.getBody()
                            + "\"  sentry.message.template = "
                            + attribute(event, "sentry.message.template")
                            + "  parameter.0 = "
                            + attribute(event, "sentry.message.parameter.0"));
                    return null;
                  });
        });

    System.out.println("log4j-core " + LoggerContext.class.getPackage().getImplementationVersion());
    System.out.println("sentry     " + Sentry.class.getPackage().getImplementationVersion());
    Logger log = LogManager.getLogger(SentryRepro.class);
    System.out.println("logger     " + log.getClass().getSimpleName() + " " + log.getMessageFactory().getClass().getSimpleName());

    say("info(\"user {} did {}\", \"a\", 1)");
    log.info("user {} did {}", "a", 1);
    say("info(\"plain text\")");
    log.info("plain text");
    say("info(\"no placeholder\", \"x\")");
    log.info("no placeholder", "x");
    say("printf(Level.INFO, \"%s-%d\", \"a\", 1)");
    log.printf(org.apache.logging.log4j.Level.INFO, "%s-%d", "a", 1);
    say("info((Object) 42)");
    log.info((Object) Integer.valueOf(42));
    say("info(new StringMapMessage().with(\"k\", \"v\"))");
    log.info(new StringMapMessage().with("k", "v"));
    say("info(new StructuredDataMessage(\"id1\", \"sd text\", \"audit\"))");
    log.info(new StructuredDataMessage("id1", "sd text", "audit"));
    say("info(new ObjectMessage(42))");
    log.info(new ObjectMessage(42));
    say("info(new MessageFormatMessage(\"mf {0}\", \"a\"))");
    log.info(new MessageFormatMessage("mf {0}", "a"));
    say("info((Message) new CustomMessage())  no getFormat() override");
    log.info((Message) new CustomMessage());
    LogManager.shutdown();
    Sentry.close();
  }

  static String attribute(io.sentry.SentryLogEvent event, String name) {
    Object value = event.getAttributes() == null ? null : event.getAttributes().get(name);
    return value == null ? "(absent)" : json(value);
  }

  static void say(String text) {
    System.out.println();
    System.out.println(text);
  }
}
