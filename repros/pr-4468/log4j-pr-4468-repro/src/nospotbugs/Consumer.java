import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.plugins.di.Key;

public class Consumer {
    static LoggerContext context;
    static LogEvent event;
    static Key<String> key;
}
