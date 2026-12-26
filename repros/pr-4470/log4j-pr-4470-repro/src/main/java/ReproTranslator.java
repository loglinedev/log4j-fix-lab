import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.async.AsyncLoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.util.Constants;

public class ReproTranslator {

    private static final String ASYNC_LOGGER = "org.apache.logging.log4j.core.async.AsyncLogger";

    static final class PathAppender extends AbstractAppender {
        final Map<String, String> paths = new ConcurrentHashMap<>();

        PathAppender() {
            super("path", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(final LogEvent event) {
            final String text = event.getMessage().getFormattedMessage();
            if (!text.startsWith("case-")) {
                return;
            }
            String translator = "no-AsyncLogger-frame";
            boolean queueFull = false;
            for (final StackTraceElement frame : new Throwable().getStackTrace()) {
                if (!ASYNC_LOGGER.equals(frame.getClassName())) {
                    continue;
                }
                if (frame.getMethodName().equals("handleRingBufferFull")) {
                    queueFull = true;
                }
                if (frame.getMethodName().startsWith("logWith")) {
                    translator = frame.getMethodName();
                    break;
                }
            }
            paths.put(
                    text,
                    translator + " handleRingBufferFull=" + queueFull + " thread="
                            + Thread.currentThread().getName());
        }
    }

    public static void main(final String[] args) throws Exception {
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final String setter = System.getProperty("repro.setUseThreadLocals");
        if (setter != null) {
            ((AsyncLoggerContext) context).setUseThreadLocals(Boolean.parseBoolean(setter));
        }
        final Configuration config = context.getConfiguration();
        final PathAppender path = new PathAppender();
        path.start();
        config.addAppender(path);
        config.getRootLogger().addAppender(path, null, null);
        context.updateLoggers();
        System.out.println("info context=" + context.getClass().getName() + " setUseThreadLocals="
                + (setter == null ? "not-called" : "called(" + Boolean.parseBoolean(setter) + ")")
                + " Constants.ENABLE_THREADLOCALS=" + Constants.ENABLE_THREADLOCALS);

        Repro.main(args);

        for (final Map.Entry<String, String> entry : new TreeMap<>(path.paths).entrySet()) {
            System.out.println("path " + entry.getKey() + " " + entry.getValue());
        }
    }
}
