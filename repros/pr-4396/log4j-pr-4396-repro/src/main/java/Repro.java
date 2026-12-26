import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.ParameterizedMessage;
import org.apache.logging.log4j.message.SimpleMessage;

public final class Repro {
    public static void main(final String[] args) {
        final Logger logger = LogManager.getLogger(Repro.class);
        System.out.println("== 1. through the configuration, pattern [%p] %m{html}%n");
        logger.info("Hello");
        logger.info("User {} said: {}", "<b>Tom & Jerry</b>", "\"it's\"");
        System.out.println("== 2. layout only, one line per case");
        show("plain", "%m{html}", new SimpleMessage("Hello"));
        show("markup", "%m{html}", new ParameterizedMessage("User {} said: {}", "<b>Tom & Jerry</b>", "\"it's\""));
        show("apostrophe", "%m{html}", new SimpleMessage("it's"));
        show("control U+0001", "%m{html}", new SimpleMessage("a\u0001b"));
        show("lone low surrogate", "%m{html}", new SimpleMessage("a\uDC00b"));
        show("lone high surrogate", "%m{html}", new SimpleMessage("a\uD83Db"));
        show("emoji pair", "%m{html}", new SimpleMessage("a😀b"));
        show("empty", "%m{html}", new SimpleMessage(""));
        show("prefix kept", "<td>%m{html}</td>", new SimpleMessage("<x>"));
        show("no option", "%m", new SimpleMessage("<x>"));
        show("unknown option", "%m{nosuchoption}", new SimpleMessage("<x>"));
        show("enc html", "%enc{%m}{HTML}", new SimpleMessage("it's <x>"));
        System.out.println("== 3. cost of a message made only of '<'");
        for (final int n : new int[] {20_000, 40_000, 80_000, 160_000}) {
            final StringBuilder sb = new StringBuilder(n);
            for (int i = 0; i < n; i++) {
                sb.append('<');
            }
            final PatternLayout layout = PatternLayout.newBuilder().withPattern("%m{html}").build();
            final Log4jLogEvent event = event(new SimpleMessage(sb.toString()));
            layout.toSerializable(event);
            final long start = System.nanoTime();
            final int length = layout.toSerializable(event).length();
            System.out.println("n=" + n + " outputLength=" + length + " ms=" + (System.nanoTime() - start) / 1_000_000);
        }
    }

    private static Log4jLogEvent event(final Message message) {
        return Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(message)
                .build();
    }

    private static void show(final String name, final String pattern, final Message message) {
        final PatternLayout layout = PatternLayout.newBuilder().withPattern(pattern).build();
        final String out = layout.toSerializable(event(message));
        final StringBuilder hex = new StringBuilder();
        for (final char c : out.toCharArray()) {
            hex.append(c < 0x20 || c > 0x7e ? String.format("\\u%04X", (int) c) : String.valueOf(c));
        }
        System.out.println(name + " | " + pattern + " | [" + hex + "]");
    }
}
