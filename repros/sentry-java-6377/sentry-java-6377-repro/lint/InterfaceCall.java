import org.apache.logging.log4j.message.Message;

public class InterfaceCall {
  static String template(Message message) {
    return message.getFormat();
  }
}
