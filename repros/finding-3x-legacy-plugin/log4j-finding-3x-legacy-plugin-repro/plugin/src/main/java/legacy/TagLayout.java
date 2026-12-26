package legacy;

import java.nio.charset.StandardCharsets;
import org.apache.logging.log4j.core.Layout;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.Node;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;
import org.apache.logging.log4j.core.layout.AbstractStringLayout;

@Plugin(name = "TagLayout", category = Node.CATEGORY, elementType = Layout.ELEMENT_TYPE, printObject = true)
public final class TagLayout extends AbstractStringLayout {
    private final String tag;

    private TagLayout(final String tag) {
        super(StandardCharsets.UTF_8);
        this.tag = tag;
    }

    @PluginFactory
    public static TagLayout createLayout(@PluginAttribute("tag") final String tag) {
        return new TagLayout(tag);
    }

    @Override
    public String toSerializable(final LogEvent event) {
        return "LAYOUT " + tag + " " + event.getMessage().getFormattedMessage() + System.lineSeparator();
    }
}
