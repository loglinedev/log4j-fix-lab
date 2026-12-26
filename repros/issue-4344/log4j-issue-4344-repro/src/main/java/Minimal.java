import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.message.SimpleMessage;

public final class Minimal {
    public static void main(final String[] args) {
        int failed = 0;
        failed += check("%m{html}", "Hello", "Hello");
        failed += check("%msg{html}", "Hello", "Hello");
        failed += check("%message{html}", "Hello", "Hello");
        failed += check("%m{HTML}", "Hello", "Hello");
        failed += check("%m", "Hello", "Hello");
        failed += check("%m{html}", "<b>a & b</b>", "&lt;b&gt;a &amp; b&lt;/b&gt;");
        System.out.println(failed == 0 ? "RESULT all cases pass" : "RESULT " + failed + " case(s) fail");
    }

    private static int check(final String pattern, final String message, final String expected) {
        final PatternLayout layout = PatternLayout.newBuilder().withPattern(pattern).build();
        final String actual = layout.toSerializable(Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage(message))
                .build());
        final boolean ok = expected.equals(actual);
        System.out.println((ok ? "PASS" : "FAIL") + " pattern=" + pattern + " message=[" + message + "] expected=["
                + expected + "] observed=[" + actual + "]");
        return ok ? 0 : 1;
    }
}
