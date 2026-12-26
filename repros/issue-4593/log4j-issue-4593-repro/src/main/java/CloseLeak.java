import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.spi.AbstractLoggerAdapter;
import org.apache.logging.log4j.spi.LoggerContext;
import org.apache.logging.log4j.spi.LoggerContextShutdownEnabled;

public class CloseLeak {
    static class Adapter extends AbstractLoggerAdapter<Object> {
        @Override
        protected Object newLogger(String name, LoggerContext context) {
            return new Object();
        }

        @Override
        protected LoggerContext getContext() {
            return LogManager.getContext(false);
        }
    }

    public static void main(String[] args) {
        Adapter adapter = new Adapter();
        adapter.getLogger("test");
        adapter.close();
        LoggerContextShutdownEnabled context = (LoggerContextShutdownEnabled) LogManager.getContext(false);
        System.out.println(context.getListeners().contains(adapter));
    }
}
