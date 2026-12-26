import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.apache.logging.log4j.core.util.ContextDataProvider;

public class ExtraProvider implements ContextDataProvider {
    private static final Map<String, String> DATA = build(Integer.getInteger("extra.entries", 3));

    private static Map<String, String> build(final int entries) {
        if (entries == 0) {
            return Collections.emptyMap();
        }
        final Map<String, String> map = new HashMap<>();
        final String[] names = {"trace_id", "span_id", "trace_flags", "x1", "x2", "x3", "x4", "x5"};
        for (int i = 0; i < entries; i++) {
            map.put(names[i], "v" + i);
        }
        return Collections.unmodifiableMap(map);
    }

    @Override
    public Map<String, String> supplyContextData() {
        return DATA;
    }
}
