import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;

public class ReloadingMarkConfiguration extends SetupMarkConfiguration {
    public ReloadingMarkConfiguration(LoggerContext ctx, ConfigurationSource source) {
        super(ctx, source);
    }

    @Override
    public Configuration reconfigure() {
        try {
            return new ReloadingMarkConfiguration(getLoggerContext(), getConfigurationSource().resetInputStream());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
