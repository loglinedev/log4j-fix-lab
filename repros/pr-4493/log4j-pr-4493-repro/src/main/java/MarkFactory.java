import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationFactory;
import org.apache.logging.log4j.core.config.ConfigurationSource;

public class MarkFactory extends ConfigurationFactory {
    private final boolean reloading;

    public MarkFactory(boolean reloading) {
        this.reloading = reloading;
    }

    @Override
    protected String[] getSupportedTypes() {
        return new String[] {".xml"};
    }

    @Override
    public Configuration getConfiguration(LoggerContext loggerContext, ConfigurationSource source) {
        return reloading
                ? new ReloadingMarkConfiguration(loggerContext, source)
                : new SetupMarkConfiguration(loggerContext, source);
    }
}
