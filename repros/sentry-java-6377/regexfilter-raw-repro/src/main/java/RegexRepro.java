import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.message.ParameterizedMessage;

public class RegexRepro {
  public static void main(String[] args) {
    Logger log = LogManager.getLogger(RegexRepro.class);
    System.out.println(
        "log4j-core "
            + LoggerContext.class.getPackage().getImplementationVersion()
            + " messageFactory "
            + log.getMessageFactory().getClass().getSimpleName()
            + " logger "
            + log.getClass().getSimpleName());
    log.info("user {} did {}", "a", 1);
    log.info(new ParameterizedMessage("user {} did {}", "b", 2));
    LogManager.shutdown();
  }
}
