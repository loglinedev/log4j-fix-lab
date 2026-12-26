import org.apache.logging.log4j.message.MessageFormatMessage;
import org.apache.logging.log4j.message.ParameterizedMessage;
import org.apache.logging.log4j.message.ReusableParameterizedMessage;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.message.StringFormattedMessage;

public class ConcreteCall {
  static String template(ParameterizedMessage message) {
    return message.getFormat();
  }

  static String template(ReusableParameterizedMessage message) {
    return message.getFormat();
  }

  static String template(StringFormattedMessage message) {
    return message.getFormat();
  }

  static String template(MessageFormatMessage message) {
    return message.getFormat();
  }

  static String template(SimpleMessage message) {
    return message.getFormat();
  }
}
