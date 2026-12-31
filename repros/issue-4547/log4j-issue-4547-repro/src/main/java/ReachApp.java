import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.message.MessageFormatMessage;
import org.apache.logging.log4j.message.ParameterizedMessage;
import org.apache.logging.log4j.message.StringFormattedMessage;
import org.apache.logging.log4j.message.StructuredDataMessage;

public class ReachApp {
  public static void main(String[] args) {
    Logger log = LogManager.getLogger(ReachApp.class);
    System.out.println(
        "log4j-core "
            + LoggerContext.class.getPackage().getImplementationVersion()
            + " messageFactory "
            + log.getMessageFactory().getClass().getSimpleName()
            + " logger "
            + log.getClass().getSimpleName());
    log.info("user {} did {}", "a", 1);
    log.info(new ParameterizedMessage("user {} did {}", "b", 2));
    log.printf(Level.INFO, "user %s did %d", "c", 3);
    log.info(new StringFormattedMessage("user %s did %d", "d", 4));
    log.info(new MessageFormatMessage("user {0} did {1}", "e", 5));
    log.info(new StructuredDataMessage("id1", "user sd did 6", "audit"));
    LogManager.shutdown();
  }
}
