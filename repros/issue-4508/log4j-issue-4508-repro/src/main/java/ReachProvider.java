import java.util.Map;
import org.apache.logging.log4j.core.util.ContextDataProvider;

public class ReachProvider implements ContextDataProvider {
    @Override
    public Map<String, String> supplyContextData() {
        return Map.of("trace_id", "t", "span_id", "s", "trace_flags", "f");
    }
}
