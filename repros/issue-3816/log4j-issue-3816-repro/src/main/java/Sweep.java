import java.util.Locale;
import java.util.TimeZone;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.core.time.MutableInstant;
import org.apache.logging.log4j.core.util.internal.instant.InstantPatternFormatter;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * Formats explicit instants through {@code %d{pattern}{UTC}} and prints the precision the instant formatter reports.
 * Every event carries an explicit time; nothing reads the wall clock.
 */
public class Sweep {

    static final long EPOCH_SECOND = 1_700_000_000L;

    static final int[] NANOS = {0, 1, 123_456_789, 999_999_999};

    static final int[] SAME_MILLI_SEQUENCE = {123_456_789, 123_456_999, 123_457_000, 123_999_999, 124_000_000};

    static final String[] PATTERNS = {
        "n",
        "nnn",
        "nnnnnn",
        "nnnnnnnnn",
        "HH:mm:ss,nnn",
        "HH:mm:ss,nnnnnn",
        "HH:mm:ss,nnnnnnnnn",
        "yyyy-MM-dd HH:mm:ss,nnnnnn",
        "yyyy-MM-dd HH:mm:ss,nnnnnnnnn",
        "yyyy-MM-dd'T'HH:mm:ss.nnnnnn",
        "HH:mm:ss,SSSnnnnnn",
        "HH:mm:ss 'min'",
        "S",
        "SSS",
        "HH:mm:ss,SSS",
        "HH:mm:ss.SSSSSS",
        "HH:mm:ss.SSSSSSSSS",
        "HH:mm:ss"
    };

    public static void main(final String[] args) {
        System.out.println("log4j-core jar            : " + jarOf(PatternLayout.class));
        System.out.println("log4j2.instantFormatter   : " + System.getProperty("log4j2.instantFormatter", "(not set)"));
        System.out.println("LEGACY_FORMATTERS_ENABLED : " + InstantPatternFormatter.LEGACY_FORMATTERS_ENABLED);
        System.out.println("instant                   : epoch second " + EPOCH_SECOND + " (2023-11-14T22:13:20Z) plus the nanoseconds shown");
        System.out.println();
        for (final String pattern : PATTERNS) {
            System.out.println("pattern " + pattern);
            System.out.println("   formatter / precision : " + precision(pattern));
            for (final int nanos : NANOS) {
                System.out.println(String.format("   nanos %9d       : %s", nanos, render(layout(pattern), nanos)));
            }
            final PatternLayout shared = layout(pattern);
            final StringBuilder sequence = new StringBuilder();
            for (final int nanos : SAME_MILLI_SEQUENCE) {
                sequence.append(sequence.length() == 0 ? "" : " | ").append(render(shared, nanos));
            }
            System.out.println("   one layout, 5 instants: " + sequence);
        }
    }

    static String precision(final String pattern) {
        try {
            final InstantPatternFormatter formatter = InstantPatternFormatter.newBuilder()
                    .setPattern(pattern)
                    .setLocale(Locale.ROOT)
                    .setTimeZone(TimeZone.getTimeZone("UTC"))
                    .build();
            return formatter.getClass().getSimpleName() + " / " + formatter.getPrecision();
        } catch (final Throwable t) {
            return "builder threw " + t;
        }
    }

    static PatternLayout layout(final String pattern) {
        try {
            return PatternLayout.newBuilder()
                    .withConfiguration(new DefaultConfiguration())
                    .withPattern("%d{" + pattern + "}{UTC}")
                    .build();
        } catch (final Throwable t) {
            System.out.println("   layout threw          : " + t);
            return null;
        }
    }

    static String render(final PatternLayout layout, final int nanos) {
        if (layout == null) {
            return "no layout";
        }
        try {
            return "[" + layout.toSerializable(event(nanos)) + "]";
        } catch (final Throwable t) {
            return "threw " + t;
        }
    }

    static LogEvent event(final int nanos) {
        final MutableInstant instant = new MutableInstant();
        instant.initFromEpochSecond(EPOCH_SECOND, nanos);
        return Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("m"))
                .setInstant(instant)
                .build();
    }

    static String jarOf(final Class<?> type) {
        final String path = type.getProtectionDomain().getCodeSource().getLocation().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
