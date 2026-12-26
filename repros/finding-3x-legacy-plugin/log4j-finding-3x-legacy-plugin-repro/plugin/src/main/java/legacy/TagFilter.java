package legacy;

import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.Node;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginBuilderAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginBuilderFactory;
import org.apache.logging.log4j.core.filter.AbstractFilter;

@Plugin(name = "TagFilter", category = Node.CATEGORY, elementType = Filter.ELEMENT_TYPE, printObject = true)
public final class TagFilter extends AbstractFilter {
    private final String deny;

    private TagFilter(final String deny) {
        super(Result.NEUTRAL, Result.DENY);
        this.deny = deny;
    }

    @Override
    public Result filter(final LogEvent event) {
        return event.getMessage().getFormattedMessage().contains(deny) ? Result.DENY : Result.NEUTRAL;
    }

    @PluginBuilderFactory
    public static Builder newBuilder() {
        return new Builder();
    }

    public static final class Builder implements org.apache.logging.log4j.core.util.Builder<TagFilter> {
        @PluginBuilderAttribute
        private String deny = "secret";

        public Builder setDeny(final String deny) {
            this.deny = deny;
            return this;
        }

        @Override
        public TagFilter build() {
            return new TagFilter(deny);
        }
    }
}
