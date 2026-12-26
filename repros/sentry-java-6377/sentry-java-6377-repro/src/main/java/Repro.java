import java.util.Arrays;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.MessageFormatMessage;
import org.apache.logging.log4j.message.ObjectMessage;
import org.apache.logging.log4j.message.ParameterizedMessage;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.message.StringFormattedMessage;
import org.apache.logging.log4j.message.StringMapMessage;

public class Repro {

  static String label = "";

  static final class Capture extends AbstractAppender {
    Capture() {
      super("capture", null, null, true, Property.EMPTY_ARRAY);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void append(LogEvent event) {
      Message m = event.getMessage();
      String format = m.getFormat();
      String formatted = m.getFormattedMessage();
      boolean template = format != null && !formatted.equals(format);
      System.out.printf(
          "%-34s | %-30s | getFormat=%-22s | formatted=%-18s | params=%-8s | sentry.message.template=%s%n",
          label,
          m.getClass().getSimpleName(),
          quote(format),
          quote(formatted),
          Arrays.toString(m.getParameters()),
          template ? quote(format) : "(not set)");
    }
  }

  static String quote(String s) {
    return s == null ? "null" : "\"" + s + "\"";
  }

  public static void main(String[] args) {
    LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
    Configuration config = ctx.getConfiguration();
    LoggerConfig root = config.getRootLogger();
    for (String name : root.getAppenders().keySet().toArray(new String[0])) {
      root.removeAppender(name);
    }
    Capture capture = new Capture();
    capture.start();
    root.addAppender(capture, Level.ALL, null);
    root.setLevel(Level.ALL);
    ctx.updateLoggers();

    System.out.println("log4j-api  " + LogManager.class.getPackage().getImplementationVersion());
    System.out.println("log4j-core " + LoggerContext.class.getPackage().getImplementationVersion());
    System.out.println("messageFactory " + LogManager.getLogger(Repro.class).getMessageFactory().getClass().getSimpleName());

    Logger log = LogManager.getLogger(Repro.class);
    label = "info(\"user {} did {}\", a, 1)";
    log.info("user {} did {}", "a", 1);
    label = "info(\"plain text\")";
    log.info("plain text");
    label = "info(\"braces {} no args\")";
    log.info("braces {} no args");
    label = "info(\"one {}\", a, b) extra arg";
    log.info("one {}", "a", "b");
    label = "printf(\"%s-%d\", a, 1)";
    log.printf(Level.INFO, "%s-%d", "a", 1);
    label = "new ParameterizedMessage";
    log.info(new ParameterizedMessage("pm {}", "a"));
    label = "new SimpleMessage";
    log.info((Message) new SimpleMessage("simple"));
    label = "new ObjectMessage(42)";
    log.info(new ObjectMessage(42));
    label = "new StringFormattedMessage";
    log.info(new StringFormattedMessage("sf %s", "a"));
    label = "new MessageFormatMessage";
    log.info(new MessageFormatMessage("mf {0}", "a"));
    label = "new StringMapMessage k=v";
    log.info(new StringMapMessage().with("k", "v"));
  }
}
