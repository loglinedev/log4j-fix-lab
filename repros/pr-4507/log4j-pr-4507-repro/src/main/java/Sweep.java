import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.filter.Filterable;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.impl.MutableLogEvent;

public class Sweep {

    private static int ok;
    private static int thrown;

    public static void main(final String[] args) throws Exception {
        Status.listen();
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration configuration = context.getConfiguration();
        Status.print("status after configuration start");
        final LogEvent event = Log4jLogEvent.newBuilder()
                .setLoggerName("repro.Sweep")
                .setLoggerFqcn("org.apache.logging.log4j.core.Logger")
                .setLevel(Level.INFO)
                .build();
        System.out.println("event class " + event.getClass().getSimpleName() + ", getMessage() = " + event.getMessage());

        final Map<String, Appender> appenders = new TreeMap<>(configuration.getAppenders());
        for (final Map.Entry<String, Appender> entry : appenders.entrySet()) {
            final Appender appender = entry.getValue();
            final String name = entry.getKey();
            if (name.equals("Sink")) {
                continue;
            }
            final Filter filter = appender instanceof Filterable ? ((Filterable) appender).getFilter() : null;
            if (filter != null) {
                run(name + ".filter(LogEvent)", () -> filter.filter(event));
            } else if (appender.getLayout() != null) {
                run(name + ".toByteArray(LogEvent)", () -> {
                    final byte[] bytes = appender.getLayout().toByteArray(event);
                    return bytes == null ? null : new String(bytes, "UTF-8").trim();
                });
            } else {
                run(name + ".append(LogEvent)", () -> {
                    appender.append(event);
                    return "appended";
                });
            }
        }
        run("org.apache.log4j.bridge.LogEventAdapter.getRenderedMessage()", () ->
                new org.apache.log4j.bridge.LogEventAdapter(event).getRenderedMessage());
        run("org.apache.log4j.bridge.LogEventAdapter.getMessage()", () ->
                new org.apache.log4j.bridge.LogEventAdapter(event).getMessage());
        run("Log4jLogEvent.toString()", event::toString);
        run("Log4jLogEvent.serialize + deserialize, getMessage()", () -> {
            final Log4jLogEvent copy = Log4jLogEvent.deserialize(Log4jLogEvent.serialize(event, false));
            return copy.getMessage() == null
                    ? null
                    : copy.getMessage().getClass().getSimpleName() + "(\""
                            + copy.getMessage().getFormattedMessage() + "\")";
        });
        run("Log4jLogEvent.createMemento, getMessage()", () -> Log4jLogEvent.createMemento(event)
                .getMessage());
        run("MutableLogEvent.initFrom(event), getMessage()", () -> {
            final MutableLogEvent mutable = new MutableLogEvent();
            mutable.initFrom(event);
            return mutable.getMessage().getClass().getSimpleName() + "(\""
                    + mutable.getMessage().getFormattedMessage() + "\")";
        });
        run("new MutableLogEvent(), nothing set, getMessage()", () -> {
            final MutableLogEvent mutable = new MutableLogEvent();
            return mutable.getMessage().getClass().getSimpleName() + "(\""
                    + mutable.getMessage().getFormattedMessage() + "\")";
        });
        Thread.sleep(300);
        LogManager.shutdown();
        System.out.println("total: " + (ok + thrown) + " consumers, " + ok + " handle a null message, " + thrown
                + " throw");
        Status.print("status during the sweep");
    }

    private static void run(final String name, final Callable<Object> call) {
        String result;
        try {
            final Object value = call.call();
            String text = String.valueOf(value).replace("\n", "\\n").replace("\r", "\\r");
            if (text.length() > 110) {
                text = text.substring(0, 110) + "...";
            }
            result = "ok     -> " + text;
            ok++;
        } catch (final Throwable t) {
            StackTraceElement frame = t.getStackTrace()[0];
            for (final StackTraceElement element : t.getStackTrace()) {
                if (element.getClassName().startsWith("org.apache.log")) {
                    frame = element;
                    break;
                }
            }
            result = "THROWS -> " + t.getClass().getSimpleName() + " at " + frame.getClassName().replaceAll(".*\\.", "")
                    + "." + frame.getMethodName() + ":" + frame.getLineNumber();
            thrown++;
        }
        System.out.println(String.format("%-62s %s", name, result));
    }
}
