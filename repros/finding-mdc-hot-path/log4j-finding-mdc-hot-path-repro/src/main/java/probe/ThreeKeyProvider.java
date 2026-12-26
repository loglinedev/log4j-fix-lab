package probe;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.apache.logging.log4j.core.util.ContextDataProvider;

public final class ThreeKeyProvider implements ContextDataProvider {
    private static final boolean FRESH = "fresh".equals(System.getProperty("probe.provider"));
    private static final Map<String, String> STATIC = Collections.emptyMap();
    private static final Map<String, String> CONST = build();

    private static Map<String, String> build() {
        final Map<String, String> map = new HashMap<>(STATIC);
        map.put("trace_id", "0af7651916cd43dd8448eb211c80319c");
        map.put("span_id", "b7ad6b7169203331");
        map.put("trace_flags", "01");
        return map;
    }

    @Override
    public Map<String, String> supplyContextData() {
        return FRESH ? build() : CONST;
    }
}
