import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.Node;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;

public class CustomXmlConfiguration extends XmlConfiguration {
    public CustomXmlConfiguration(LoggerContext ctx, ConfigurationSource source) {
        super(ctx, source);
    }

    @Override
    public void setup() {
        super.setup();
        for (Node loggers : getRootNode().getChildren()) {
            if ("Loggers".equals(loggers.getName())) {
                Node template = loggers.getChildren().get(0);
                Node node = new Node(loggers, "Logger", template.getType());
                node.getAttributes().put("name", "from.setup");
                node.getAttributes().put("level", "trace");
                loggers.getChildren().add(node);
            }
        }
    }

    @Override
    public Configuration reconfigure() {
        try {
            return new CustomXmlConfiguration(getLoggerContext(), getConfigurationSource().resetInputStream());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
