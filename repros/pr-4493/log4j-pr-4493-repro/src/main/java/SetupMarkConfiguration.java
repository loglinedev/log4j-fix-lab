import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Node;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;

public class SetupMarkConfiguration extends XmlConfiguration {
    public SetupMarkConfiguration(LoggerContext ctx, ConfigurationSource source) {
        super(ctx, source);
    }

    @Override
    public void setup() {
        super.setup();
        for (Node loggers : getRootNode().getChildren()) {
            if ("Loggers".equals(loggers.getName()) && !loggers.getChildren().isEmpty()) {
                boolean present = false;
                for (Node child : loggers.getChildren()) {
                    present |= "from.setup".equals(child.getAttributes().get("name"));
                }
                if (!present) {
                    Node template = loggers.getChildren().get(0);
                    Node node = new Node(loggers, "Logger", template.getType());
                    node.getAttributes().put("name", "from.setup");
                    node.getAttributes().put("level", "trace");
                    loggers.getChildren().add(node);
                }
            }
        }
    }

    public void postConfigure(Configuration target) {
        if (!target.getLoggers().containsKey("programmatic")) {
            target.addLogger("programmatic", new LoggerConfig("programmatic", Level.TRACE, true));
        }
    }
}
