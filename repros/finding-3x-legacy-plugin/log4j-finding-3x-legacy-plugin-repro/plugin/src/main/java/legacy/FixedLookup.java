package legacy;

import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.lookup.StrLookup;

@Plugin(name = "fixed", category = StrLookup.CATEGORY)
public final class FixedLookup implements StrLookup {
    @Override
    public String lookup(final String key) {
        return "lookup-" + key;
    }

    @Override
    public String lookup(final LogEvent event, final String key) {
        return lookup(key);
    }
}
