import org.apache.logging.log4j.message.Message;

public class CustomMessage implements Message {
  @Override
  public String getFormattedMessage() {
    return "custom text";
  }

  @Override
  public Object[] getParameters() {
    return null;
  }

  @Override
  public Throwable getThrowable() {
    return null;
  }
}
