import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.db.jpa.converter.ThrowableAttributeConverter;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.core.lookup.JavaLookup;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.message.StringMapMessage;

public class Repro {

    public static class DefaultConstructorException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public DefaultConstructorException() {
            super("Message from default constructor.");
        }
    }

    interface Case {
        String run() throws Exception;
    }

    private static void check(final String name, final String expected, final Case c) {
        String observed;
        try {
            observed = String.valueOf(c.run());
        } catch (final Throwable t) {
            observed = "threw " + t;
        }
        System.out.println((expected.equals(observed) ? "PASS" : "FAIL") + " | " + name + " | expected "
                + expected.replace("\n", "\\n") + " | observed " + observed.replace("\n", "\\n"));
    }

    private static String format(final long timeMillis) {
        final PatternLayout layout = PatternLayout.newBuilder()
                .withPattern("%d{yyyy-MM-dd HH:mm:ss.SSS}{UTC}")
                .build();
        final LogEvent event = Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("m"))
                .setTimeMillis(timeMillis)
                .build();
        return layout.toSerializable(event);
    }

    public static void main(final String[] args) {
        final ThrowableAttributeConverter converter = new ThrowableAttributeConverter();
        check("#4373 JPA message with a line break round-trips", "line one\nline two", () -> converter
                .convertToEntityAttribute(converter.convertToDatabaseColumn(new RuntimeException("line one\nline two")))
                .getMessage());
        check(
                "#4401 (not in the PR) JPA message of an exception with only a no-arg constructor",
                "Message from default constructor.",
                () -> converter
                        .convertToEntityAttribute(converter.convertToDatabaseColumn(new DefaultConstructorException()))
                        .getMessage());
        check("#4458 ${java:nosuchkey} resolves to null", "null", () -> new JavaLookup().lookup("nosuchkey"));
        check("#4400 %d 1.5 seconds before the epoch", "1969-12-31 23:59:58.500", () -> format(-1500L));
        check("#4489 (open, not in the PR) %d one millisecond before the epoch", "1969-12-31 23:59:59.999", () -> format(-1L));
        check("#4419 setAllLevels(com.foo) leaves com.foobar alone", "INFO", () -> {
            Configurator.setLevel("com.foo", Level.INFO);
            Configurator.setLevel("com.foobar", Level.INFO);
            Configurator.setAllLevels("com.foo", Level.DEBUG);
            return LogManager.getLogger("com.foobar").getLevel() + "";
        });
        check("#4419 control: setAllLevels(com.foo) changes com.foo.bar", "DEBUG", () -> {
            Configurator.setLevel("com.foo.bar", Level.INFO);
            Configurator.setAllLevels("com.foo", Level.DEBUG);
            return LogManager.getLogger("com.foo.bar").getLevel() + "";
        });
        check("#4370 reverted: map message output is unchanged from 2.26.1", "path=\"C:\\tmp\"", () -> new StringMapMessage()
                .with("path", "C:\\tmp")
                .getFormattedMessage());
    }
}
