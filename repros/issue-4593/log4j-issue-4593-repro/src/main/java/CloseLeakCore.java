import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.spi.AbstractLoggerAdapter;

public class CloseLeakCore {
    static final class Adapter extends AbstractLoggerAdapter<Object> {
        private final LoggerContext context;

        Adapter(final LoggerContext context) {
            this.context = context;
        }

        @Override
        protected Object newLogger(final String name, final org.apache.logging.log4j.spi.LoggerContext ctx) {
            return new Object();
        }

        @Override
        protected org.apache.logging.log4j.spi.LoggerContext getContext() {
            return context;
        }
    }

    private static long count(final LoggerContext context, final Object adapter) {
        return context.getListeners() == null ? 0 : context.getListeners().stream().filter(l -> l == adapter).count();
    }

    public static void main(final String[] args) {
        final LoggerContext context = new LoggerContext("issue4593");
        context.start();
        final Adapter adapter = new Adapter(context);
        adapter.getLogger("test");
        System.out.println("registered after getLogger: " + count(context, adapter));
        adapter.close();
        System.out.println("registered after close(): " + count(context, adapter));
        adapter.getLogger("test");
        adapter.contextShutdown(context);
        adapter.getLogger("test");
        System.out.println("registered after reuse of a shut-down context: " + count(context, adapter));
        adapter.close();
        System.out.println("registered after second close(): " + count(context, adapter));
        context.stop();
        System.out.println("RESULT: " + (count(context, adapter) == 0 ? "listener removed" : "listener still registered (bug)"));
    }
}
