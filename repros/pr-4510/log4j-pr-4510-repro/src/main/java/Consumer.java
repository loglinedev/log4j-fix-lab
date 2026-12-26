import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.FileManager;
import org.apache.logging.log4j.core.util.NetUtils;
import org.apache.logging.log4j.plugins.di.Key;

public class Consumer {
    static LoggerContext context;
    static LogEvent event;
    static FileManager manager;
    static Key<String> key;

    public static void main(String[] args) {
        System.out.println(NetUtils.getLocalHostname());
    }
}
