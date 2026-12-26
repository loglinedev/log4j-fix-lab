import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.Rfc5424Layout;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * Issue #4490, the reporter's reproduction first, statement for statement, then the other claims of the issue text.
 * Run with a UTC default time zone, as the issue says.
 */
public class Issue4490 {

    static String timestamp(final Rfc5424Layout layout, final long millis) {
        final LogEvent event = Log4jLogEvent.newBuilder()
                .setTimeMillis(millis)
                .setMessage(new SimpleMessage("m"))
                .build();
        return layout.toSerializable(event).split(" ")[1];
    }

    static void line(final String name, final String expected, final String observed) {
        System.out.println((expected.equals(observed) ? "PASS" : "FAIL") + " | " + name + " | expected=" + expected
                + " | observed=" + observed);
    }

    public static void main(final String[] args) {
        System.out.println("log4j-core " + Log4jLogEvent.class.getPackage().getImplementationVersion()
                + " | user.timezone=" + ZoneId.systemDefault());

        try {
            final Rfc5424Layout layout = Rfc5424Layout.newBuilder().setAppName("app").build();
            final LogEvent event = Log4jLogEvent.newBuilder().setTimeMillis(-1).build();
            final String timestamp = layout.toSerializable(event).split(" ")[1];
            line("R1 reporter's test as written: new layout, setTimeMillis(-1), no message", "1969-12-31T23:59:59.999Z", timestamp);
        } catch (final RuntimeException error) {
            final StackTraceElement top = error.getStackTrace()[0];
            line(
                    "R1 reporter's test as written: new layout, setTimeMillis(-1), no message",
                    "1969-12-31T23:59:59.999Z",
                    "<" + error.getClass().getSimpleName() + " at " + top.getClassName() + "." + top.getMethodName() + ">");
        }

        final Rfc5424Layout layout = Rfc5424Layout.newBuilder().setAppName("app").build();
        final LogEvent event = Log4jLogEvent.newBuilder()
                .setTimeMillis(-1)
                .setMessage(new SimpleMessage("m"))
                .build();
        final String timestamp = layout.toSerializable(event).split(" ")[1];
        line("R1m reporter's test with a message, as the PR's test has it", "1969-12-31T23:59:59.999Z", timestamp);
        System.out.println("     full record: " + layout.toSerializable(event).trim());

        final Rfc5424Layout second = Rfc5424Layout.newBuilder().setAppName("app").build();
        final List<String> observed = new ArrayList<>();
        for (final long millis : new long[] {-1, -1, 1, -1}) {
            observed.add(timestamp(second, millis));
        }
        line(
                "R2 claim: stays null for every -1 ms event until another time arrives (-1,-1,1,-1 on one layout)",
                "[1969-12-31T23:59:59.999Z, 1969-12-31T23:59:59.999Z, 1970-01-01T00:00:00.001Z, 1969-12-31T23:59:59.999Z]",
                observed.toString());

        line(
                "R3 claim: -2 ms is always correct (new layout)",
                "1969-12-31T23:59:59.998Z",
                timestamp(Rfc5424Layout.newBuilder().setAppName("app").build(), -2));

        final long year999 = Instant.parse("0999-06-15T00:00:00Z").toEpochMilli();
        line(
                "R4 the issue's Related note, a separate defect: year 999 (DATE-FULLYEAR = 4DIGIT)",
                "0999-06-15T00:00:00.000Z",
                timestamp(Rfc5424Layout.newBuilder().setAppName("app").build(), year999));

        final DateTimeFormatter javaTime =
                DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneId.systemDefault());
        System.out.println("INFO | what java.time prints for the same instants with uuuu-MM-dd'T'HH:mm:ss.SSSXXX: -1 ms="
                + javaTime.format(Instant.ofEpochMilli(-1)) + ", year 999=" + javaTime.format(Instant.ofEpochMilli(year999))
                + ", 1000 ms=" + javaTime.format(Instant.ofEpochMilli(1000)));
    }
}
