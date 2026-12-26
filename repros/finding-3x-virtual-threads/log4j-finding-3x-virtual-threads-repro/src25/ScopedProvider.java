import java.util.Map;
import org.apache.logging.log4j.core.util.ContextDataProvider;

public class ScopedProvider implements ContextDataProvider {
    public static final ScopedValue<Map<String, String>> CTX = ScopedValue.newInstance();

    @Override
    public Map<String, String> supplyContextData() {
        return CTX.isBound() ? CTX.get() : Map.of();
    }
}
