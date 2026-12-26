import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.GelfLayout;
import org.apache.logging.log4j.core.layout.HtmlLayout;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.core.layout.Rfc5424Layout;
import org.apache.logging.log4j.core.layout.SyslogLayout;
import org.apache.logging.log4j.layout.template.json.JsonTemplateLayout;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * Formats one shared set of boundary instants through every formatter that receives an event time.
 * Every event carries an explicit time; nothing reads the wall clock.
 */
public class Sweep {

    /**
     * The shared boundary instants, in epoch milliseconds. 0 is left out because
     * {@code Log4jLogEvent.Builder} replaces a zero time with the clock time.
     */
    static final long[] INSTANTS = {
        -2_208_988_800_000L, -86_400_000L, -60_000L, -1_000L, -999L, -1L, 1L, 999L, 1_000L
    };

    static final class Case {
        final String group;
        final String name;
        final boolean strict;
        final Supplier<LongFunction<String>> fresh;
        final LongFunction<String> expected;

        Case(
                final String group,
                final String name,
                final boolean strict,
                final Supplier<LongFunction<String>> fresh,
                final LongFunction<String> expected) {
            this.group = group;
            this.name = name;
            this.strict = strict;
            this.fresh = fresh;
            this.expected = expected;
        }
    }

    static LogEvent event(final long millis) {
        return Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("m"))
                .setTimeMillis(millis)
                .build();
    }

    static LongFunction<String> javaTime(final String pattern, final ZoneId zone) {
        final DateTimeFormatter formatter =
                DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(zone);
        return t -> formatter.format(Instant.ofEpochMilli(t));
    }

    static String group(final String text, final String regex) {
        final Matcher matcher = Pattern.compile(regex).matcher(text);
        return matcher.find() ? matcher.group(1) : "<no match in: " + clip(text) + ">";
    }

    static String clip(final String text) {
        final String oneLine = text.replace("\r", "\\r").replace("\n", "\\n");
        return oneLine.length() > 160 ? oneLine.substring(0, 160) + "..." : oneLine;
    }

    static Case pattern(final String datePattern, final LongFunction<String> expected) {
        return new Case(
                "pattern",
                "PatternLayout %d{" + datePattern + "}{UTC}",
                true,
                () -> {
                    final PatternLayout layout = PatternLayout.newBuilder()
                            .withPattern("%d{" + datePattern + "}{UTC}")
                            .build();
                    return t -> layout.toSerializable(event(t));
                },
                expected);
    }

    static Case json(final String name, final boolean strict, final String resolver, final LongFunction<String> expected) {
        return new Case(
                "json",
                "JsonTemplateLayout timestamp " + name,
                strict,
                () -> {
                    final JsonTemplateLayout layout = JsonTemplateLayout.newBuilder()
                            .setConfiguration(new DefaultConfiguration())
                            .setEventTemplate("{\"t\":{\"$resolver\":\"timestamp\"," + resolver + "}}")
                            .build();
                    return t -> {
                        String out = layout.toSerializable(event(t)).trim();
                        if (out.startsWith("{\"t\":") && out.endsWith("}")) {
                            out = out.substring(5, out.length() - 1);
                        }
                        if (out.length() >= 2 && out.startsWith("\"") && out.endsWith("\"")) {
                            out = out.substring(1, out.length() - 1);
                        }
                        return out;
                    };
                },
                expected);
    }

    static List<Case> cases() {
        final ZoneId zone = ZoneId.systemDefault();
        final List<Case> cases = new ArrayList<>();

        cases.add(new Case(
                "rfc5424",
                "Rfc5424Layout TIMESTAMP",
                true,
                () -> {
                    final Rfc5424Layout layout =
                            Rfc5424Layout.newBuilder().setAppName("app").build();
                    return t -> layout.toSerializable(event(t)).split(" ")[1];
                },
                javaTime("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", zone)));

        cases.add(new Case(
                "other",
                "SyslogLayout (BSD) date",
                true,
                () -> {
                    final SyslogLayout layout = SyslogLayout.newBuilder().build();
                    return t -> {
                        final String out = layout.toSerializable(event(t));
                        final int start = out.indexOf('>') + 1;
                        return out.length() >= start + 15 ? out.substring(start, start + 15) : clip(out);
                    };
                },
                javaTime("MMM ppd HH:mm:ss", zone)));

        cases.add(new Case(
                "other",
                "GelfLayout timestamp",
                true,
                () -> {
                    final GelfLayout layout = GelfLayout.newBuilder()
                            .setConfiguration(new DefaultConfiguration())
                            .setHost("h")
                            .build();
                    return t -> group(layout.toSerializable(event(t)), "\"timestamp\":([^,]*),");
                },
                t -> BigDecimal.valueOf(t, 3).toPlainString()));

        final long jvmStart = ManagementFactory.getRuntimeMXBean().getStartTime();
        cases.add(new Case(
                "other",
                "HtmlLayout Time column (event time minus JVM start)",
                true,
                () -> {
                    final HtmlLayout layout = HtmlLayout.createDefaultLayout();
                    return t -> String.valueOf(
                            Long.parseLong(group(layout.toSerializable(event(t)), "<td>(-?[0-9]+)</td>")) + jvmStart);
                },
                t -> String.valueOf(t)));

        final TimeZone utc = TimeZone.getTimeZone("UTC");
        cases.add(new Case(
                "other",
                "log4j-1.2-api ISO8601DateFormat",
                true,
                () -> {
                    final java.text.DateFormat format = new org.apache.log4j.helpers.ISO8601DateFormat(utc);
                    return t -> format.format(new Date(t));
                },
                javaTime("yyyy-MM-dd HH:mm:ss,SSS", ZoneOffset.UTC)));
        cases.add(new Case(
                "other",
                "log4j-1.2-api AbsoluteTimeDateFormat",
                true,
                () -> {
                    final java.text.DateFormat format = new org.apache.log4j.helpers.AbsoluteTimeDateFormat(utc);
                    return t -> format.format(new Date(t));
                },
                javaTime("HH:mm:ss,SSS", ZoneOffset.UTC)));
        cases.add(new Case(
                "other",
                "log4j-1.2-api DateTimeDateFormat",
                true,
                () -> {
                    final java.text.DateFormat format = new org.apache.log4j.helpers.DateTimeDateFormat(utc);
                    return t -> format.format(new Date(t));
                },
                javaTime("dd MMM yyyy HH:mm:ss,SSS", ZoneOffset.UTC)));

        cases.add(pattern("yyyy-MM-dd'T'HH:mm:ss.SSS", javaTime("yyyy-MM-dd'T'HH:mm:ss.SSS", ZoneOffset.UTC)));
        cases.add(pattern("HH:mm:ss", javaTime("HH:mm:ss", ZoneOffset.UTC)));
        cases.add(pattern("yyyy-MM-dd HH:mm", javaTime("yyyy-MM-dd HH:mm", ZoneOffset.UTC)));
        cases.add(pattern("DEFAULT", javaTime("yyyy-MM-dd HH:mm:ss,SSS", ZoneOffset.UTC)));
        cases.add(pattern("UNIX", t -> String.valueOf(Math.floorDiv(t, 1000L))));
        cases.add(pattern("UNIX_MILLIS", t -> String.valueOf(t)));

        cases.add(json(
                "pattern yyyy-MM-dd'T'HH:mm:ss.SSS UTC",
                true,
                "\"pattern\":{\"format\":\"yyyy-MM-dd'T'HH:mm:ss.SSS\",\"timeZone\":\"UTC\"}",
                javaTime("yyyy-MM-dd'T'HH:mm:ss.SSS", ZoneOffset.UTC)));
        cases.add(json(
                "pattern HH:mm:ss UTC",
                true,
                "\"pattern\":{\"format\":\"HH:mm:ss\",\"timeZone\":\"UTC\"}",
                javaTime("HH:mm:ss", ZoneOffset.UTC)));
        cases.add(json(
                "epoch nanos", true, "\"epoch\":{\"unit\":\"nanos\"}", t -> String.valueOf(t * 1_000_000L)));
        cases.add(json("epoch millis", true, "\"epoch\":{\"unit\":\"millis\"}", t -> BigDecimal.valueOf(
                        t * 1_000_000L, 6)
                .toPlainString()));
        cases.add(json(
                "epoch millis rounded",
                true,
                "\"epoch\":{\"unit\":\"millis\",\"rounded\":true}",
                t -> String.valueOf(t)));
        cases.add(json(
                "epoch millis.nanos (no documented value before the epoch)",
                false,
                "\"epoch\":{\"unit\":\"millis.nanos\"}",
                t -> "0"));
        cases.add(json("epoch secs", true, "\"epoch\":{\"unit\":\"secs\"}", t -> BigDecimal.valueOf(
                        t * 1_000_000L, 9)
                .toPlainString()));
        cases.add(json(
                "epoch secs rounded",
                true,
                "\"epoch\":{\"unit\":\"secs\",\"rounded\":true}",
                t -> String.valueOf(Math.floorDiv(t, 1000L))));
        cases.add(json(
                "epoch secs.nanos (java.time nano-of-second)",
                false,
                "\"epoch\":{\"unit\":\"secs.nanos\"}",
                t -> String.valueOf(Math.floorMod(t, 1000L) * 1_000_000L)));
        return cases;
    }

    static String call(final LongFunction<String> formatter, final long t) {
        try {
            return formatter.apply(t);
        } catch (final Throwable error) {
            return "<" + error.getClass().getSimpleName() + ": " + clip(String.valueOf(error.getMessage())) + ">";
        }
    }

    static void onNewThread(final Runnable task) {
        final Thread thread = new Thread(task);
        thread.start();
        try {
            thread.join();
        } catch (final InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    static String verdict(final Case c, final boolean pass) {
        return pass ? "PASS" : c.strict ? "FAIL" : "INFO";
    }

    public static void main(final String[] args) {
        final List<String> groups = args.length == 0 ? Arrays.asList("rfc5424", "pattern", "json", "other") : Arrays.asList(args);
        System.out.println("log4j-core " + Log4jLogEvent.class.getPackage().getImplementationVersion()
                + " | user.timezone=" + ZoneId.systemDefault()
                + " | log4j2.instantFormatter=" + System.getProperty("log4j2.instantFormatter", "<default>")
                + " | log4j2.enableThreadlocals=" + System.getProperty("log4j2.enableThreadlocals", "<default>")
                + " | groups=" + groups);
        final Map<String, int[]> totals = new LinkedHashMap<>();
        for (final Case c : cases()) {
            if (!groups.contains(c.group)) {
                continue;
            }
            final int[] count = totals.computeIfAbsent(c.name, k -> new int[2]);
            for (final long t : INSTANTS) {
                onNewThread(() -> {
                    final LongFunction<String> formatter = c.fresh.get();
                    final String expected = c.expected.apply(t);
                    final String first = call(formatter, t);
                    final String repeat = call(formatter, t);
                    final boolean pass = expected.equals(first) && expected.equals(repeat);
                    count[pass ? 0 : 1]++;
                    System.out.println(verdict(c, pass) + " | FRESH | " + c.name + " | t=" + t + " | expected=" + expected
                            + " | first=" + first + " | repeat=" + repeat);
                });
            }
            onNewThread(() -> {
                final LongFunction<String> formatter = c.fresh.get();
                final List<String> wrong = new ArrayList<>();
                final long[] order = new long[INSTANTS.length * 2];
                for (int i = 0; i < INSTANTS.length; i++) {
                    order[i] = INSTANTS[i];
                    order[order.length - 1 - i] = INSTANTS[i];
                }
                for (final long t : order) {
                    final String expected = c.expected.apply(t);
                    final String observed = call(formatter, t);
                    if (!expected.equals(observed)) {
                        wrong.add(t + "->" + observed);
                    }
                }
                count[wrong.isEmpty() ? 0 : 1]++;
                System.out.println(verdict(c, wrong.isEmpty()) + " | REUSED | " + c.name
                        + " | one instance, one thread, all instants ascending then descending | wrong=" + wrong);
            });
        }
        if (groups.contains("rfc5424")) {
            onNewThread(() -> {
                final Rfc5424Layout layout =
                        Rfc5424Layout.newBuilder().setAppName("app").build();
                final List<String> observed = new ArrayList<>();
                for (final long t : new long[] {-1L, -1L, 1L, -1L}) {
                    observed.add(call(x -> layout.toSerializable(event(x)).split(" ")[1], t));
                }
                System.out.println((observed.contains("null") ? "FAIL" : "PASS")
                        + " | SEED | Rfc5424Layout, events -1,-1,1,-1 ms on one layout | observed=" + observed);
            });
            onNewThread(() -> {
                final Rfc5424Layout layout =
                        Rfc5424Layout.newBuilder().setAppName("app").build();
                final String observed = call(x -> layout.toSerializable(event(x)).split(" ")[1], Long.MIN_VALUE);
                System.out.println(("null".equals(observed) ? "INFO" : "PASS")
                        + " | SEED | Rfc5424Layout, first event at Long.MIN_VALUE ms | observed=" + observed);
            });
        }
        System.out.println("--- summary (pass/not-pass rows per formatter)");
        for (final Map.Entry<String, int[]> entry : totals.entrySet()) {
            System.out.println(entry.getValue()[1] == 0
                    ? "ok   | " + entry.getKey() + " | " + entry.getValue()[0] + " of " + (entry.getValue()[0]) + " rows"
                    : "DIFF | " + entry.getKey() + " | " + entry.getValue()[1] + " of "
                            + (entry.getValue()[0] + entry.getValue()[1]) + " rows differ");
        }
    }
}
