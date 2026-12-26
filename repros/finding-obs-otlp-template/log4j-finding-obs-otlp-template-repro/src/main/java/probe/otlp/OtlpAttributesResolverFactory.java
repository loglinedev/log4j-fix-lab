package probe.otlp;

import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;
import org.apache.logging.log4j.layout.template.json.resolver.EventResolverContext;
import org.apache.logging.log4j.layout.template.json.resolver.EventResolverFactory;
import org.apache.logging.log4j.layout.template.json.resolver.TemplateResolverConfig;
import org.apache.logging.log4j.layout.template.json.resolver.TemplateResolverFactory;

@Plugin(name = "OtlpAttributesResolverFactory", category = TemplateResolverFactory.CATEGORY)
public final class OtlpAttributesResolverFactory implements EventResolverFactory {

    private static final OtlpAttributesResolverFactory INSTANCE = new OtlpAttributesResolverFactory();

    private OtlpAttributesResolverFactory() {}

    @PluginFactory
    public static OtlpAttributesResolverFactory getInstance() {
        return INSTANCE;
    }

    @Override
    public String getName() {
        return OtlpAttributesResolver.getName();
    }

    @Override
    public OtlpAttributesResolver create(final EventResolverContext context, final TemplateResolverConfig config) {
        return new OtlpAttributesResolver();
    }
}
