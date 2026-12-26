package probe.otlp;

import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;
import org.apache.logging.log4j.layout.template.json.resolver.EventResolverContext;
import org.apache.logging.log4j.layout.template.json.resolver.EventResolverFactory;
import org.apache.logging.log4j.layout.template.json.resolver.TemplateResolverConfig;
import org.apache.logging.log4j.layout.template.json.resolver.TemplateResolverFactory;

@Plugin(name = "OtlpSeverityResolverFactory", category = TemplateResolverFactory.CATEGORY)
public final class OtlpSeverityResolverFactory implements EventResolverFactory {

    private static final OtlpSeverityResolverFactory INSTANCE = new OtlpSeverityResolverFactory();

    private OtlpSeverityResolverFactory() {}

    @PluginFactory
    public static OtlpSeverityResolverFactory getInstance() {
        return INSTANCE;
    }

    @Override
    public String getName() {
        return OtlpSeverityResolver.getName();
    }

    @Override
    public OtlpSeverityResolver create(final EventResolverContext context, final TemplateResolverConfig config) {
        return new OtlpSeverityResolver();
    }
}
