import java.util.HashMap;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.MarkerManager;
import org.apache.logging.log4j.core.AbstractLogEvent;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.lookup.EventLookup;
import org.apache.logging.log4j.core.lookup.Interpolator;
import org.apache.logging.log4j.core.lookup.PropertiesLookup;
import org.apache.logging.log4j.core.lookup.StrSubstitutor;
import org.apache.logging.log4j.message.SimpleMessage;

public class IssueRepro {

    private static final String[] KEYS = {
        "Message", "Marker", "ThreadName", "Level", "ThreadId", "Timestamp", "Exception", "Logger", "NoSuchKey"
    };

    public static void main(final String[] args) {
        Status.listen();
        final LogEvent noMessage = Log4jLogEvent.newBuilder()
                .setLoggerName("repro.Issue4502")
                .setLoggerFqcn("org.apache.logging.log4j.core.Logger")
                .setLevel(Level.INFO)
                .build();
        final LogEvent withMessage = Log4jLogEvent.newBuilder()
                .setLoggerName("repro.Issue4502")
                .setLoggerFqcn("org.apache.logging.log4j.core.Logger")
                .setLevel(Level.INFO)
                .setMarker(MarkerManager.getMarker("M"))
                .setThrown(new IllegalStateException("boom"))
                .setMessage(new SimpleMessage("Hello, world!"))
                .build();

        System.out.println("== 1. issue, first paragraph: EventLookup.lookup on a Log4jLogEvent built without a message");
        System.out.println("event.getMessage() = " + noMessage.getMessage());
        lookupAll("no message  ", noMessage);
        System.out.println("== 1b. the same keys on an event that has a message, a marker and an exception");
        lookupAll("with message", withMessage);

        System.out.println("== 1c. a custom LogEvent that keeps the defaults of AbstractLogEvent (every getter null or 0)");
        lookupAll("custom event", new AbstractLogEvent() {});

        System.out.println("== 2. issue, second paragraph: through StrSubstitutor, three evaluations");
        final StrSubstitutor substitutor =
                new StrSubstitutor(new Interpolator(new PropertiesLookup(new HashMap<String, String>())));
        final String text = "msg=[${event:Message}] logger=[${event:Logger}] level=[${event:Level}]";
        for (int i = 1; i <= 3; i++) {
            System.out.println("replace #" + i + " -> " + substitutor.replace(noMessage, text));
        }
        System.out.println("'Resolver failed to lookup event:Message' logged "
                + Status.count("Resolver failed to lookup event:Message") + " time(s) for 3 evaluations");
        Status.print("status after 3 evaluations");
        System.out.println("replace, event with a message -> " + substitutor.replace(withMessage, text));
        Status.print("status after the event with a message");
    }

    private static void lookupAll(final String label, final LogEvent event) {
        final EventLookup lookup = new EventLookup();
        for (final String key : KEYS) {
            String result;
            try {
                final String value = lookup.lookup(event, key);
                result = value == null ? "null" : "\"" + value + "\"";
            } catch (final Throwable t) {
                result = "THROWS " + t.getClass().getName() + " at " + t.getStackTrace()[0];
            }
            System.out.println(label + " | ${event:" + key + "} -> " + result);
        }
    }
}
