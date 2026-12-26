import java.util.Map;
import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.util.ContextDataProvider;

public class Repro {
  public static class ExtraProvider implements ContextDataProvider {
    @Override
    public Map<String, String> supplyContextData() {
      return Map.of("trace_id", "t", "span_id", "s", "trace_flags", "f");
    }
  }

  public static void main(String[] args) {
    Logger logger = LogManager.getLogger(Repro.class);
    logger.error("First");  // empty thread context, reused map gets capacity 4
    try (CloseableThreadContext.Instance ignored = CloseableThreadContext.put("a", "1").put("b", "2").put("c", "3").put("d", "4")) {
      logger.error("Second");  // throws
    }
  }
}
