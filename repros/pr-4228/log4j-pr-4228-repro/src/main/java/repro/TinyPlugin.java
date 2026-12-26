package repro;

import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;

@Plugin(name = "Tiny", category = "Core", elementType = "tiny")
public final class TinyPlugin {

    private final String name;

    private TinyPlugin(final String name) {
        this.name = name;
    }

    @PluginFactory
    public static TinyPlugin create(@PluginAttribute("name") final String name) {
        return new TinyPlugin(name);
    }

    public String getName() {
        return name;
    }
}
