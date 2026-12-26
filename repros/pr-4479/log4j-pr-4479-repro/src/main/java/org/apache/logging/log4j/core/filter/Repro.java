package org.apache.logging.log4j.core.filter;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.Filter.Result;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.util.Clock;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * Lives in the filter package so it can call the package-private TimeFilter constructor that takes the
 * start date. The public factory reads LocalDate.now(zone), which nothing can pin.
 */
public final class Repro {

    public static final class FixedClock implements Clock {
        static volatile long now;

        @Override
        public long currentTimeMillis() {
            return now;
        }
    }

    private static final List<String[]> ROWS = new ArrayList<>();
    private static LoggerConfig root;
    private static Appender file;
    private static int seq;

    public static void main(final String[] args) throws Exception {
        final boolean quick = args.length > 0 && "quick".equals(args[0]);
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final Configuration cfg = ctx.getConfiguration();
        root = cfg.getRootLogger();
        file = cfg.getAppender("F");
        if (file == null) {
            throw new IllegalStateException("File appender F not found, configuration is " + cfg);
        }

        final ZoneId utc = ZoneId.of("UTC");
        final ZoneId ist = ZoneId.of("Asia/Kolkata");
        final ZoneId la = ZoneId.of("America/Los_Angeles");
        final LocalDate d = LocalDate.of(2026, 11, 14);

        String c = "S1 startup, 22:00-02:00 UTC, filter created 2026-11-14";
        attach(overnight(utc, d));
        event(c, utc, d, "01:00", true);
        event(c, utc, d, "12:00", false);
        event(c, utc, d, "22:00", true);
        event(c, utc, d.plusDays(1), "01:00", true);

        c = "S2 idle days, 22:00-02:00 UTC, filter created 2026-11-12";
        attach(overnight(utc, d.minusDays(2)));
        event(c, utc, d.minusDays(2), "23:00", true);
        event(c, utc, d, "01:00", true);
        event(c, utc, d.plusDays(3), "01:00", true);

        if (!quick) {
            c = "S3 quiet day, 22:00-02:00 UTC, filter created 2026-11-13";
            attach(overnight(utc, d.minusDays(1)));
            event(c, utc, d.minusDays(1), "23:00", true);
            event(c, utc, d, "01:59", true);
            event(c, utc, d.plusDays(1), "00:30", true);
            event(c, utc, d.plusDays(1), "03:00", false);

            c = "S4 manual example, 16:00-08:00 Asia/Kolkata, filter created 2026-11-14";
            attach(new TimeFilter(LocalTime.of(16, 0), LocalTime.of(8, 0), ist, Result.ACCEPT, Result.DENY, d));
            event(c, ist, d, "07:00", true);
            event(c, ist, d, "09:00", false);
            event(c, ist, d, "17:00", true);

            c = "S5 idle then exactly at end, 22:00-02:00 UTC, filter created 2026-11-12";
            attach(overnight(utc, d.minusDays(2)));
            event(c, utc, d.minusDays(2), "23:00", true);
            event(c, utc, d, "02:00", true);
            attach(overnight(utc, d.minusDays(2)));
            event(c, utc, d.minusDays(2), "23:00", true);
            event(c, utc, d, "02:00:00.001", false);

            c = "S6 spring forward, 22:00-02:00 America/Los_Angeles, filter created 2020-03-08";
            final LocalDate sf = LocalDate.of(2020, 3, 8);
            attach(overnight(la, sf));
            event(c, la, sf, "01:00", true);
            event(c, la, sf, "03:00", null);
            event(c, la, sf, "03:00:00.001", false);
            event(c, la, sf, "22:30", true);

            c = "S7 fall back, 22:00-02:00 America/Los_Angeles, filter created 2020-11-01";
            final LocalDate fb = LocalDate.of(2020, 11, 1);
            attach(overnight(la, fb));
            event(c, la, fb, "00:30", true);
            eventAt(c, ZonedDateTime.of(fb, LocalTime.of(1, 30), la).withEarlierOffsetAtOverlap(), true);
            eventAt(c, ZonedDateTime.of(fb, LocalTime.of(1, 30), la).withLaterOffsetAtOverlap(), null);
            event(c, la, fb, "22:30", true);

            c = "S8 same-day control, 08:00-16:00 UTC, filter created 2026-11-14";
            attach(new TimeFilter(LocalTime.of(8, 0), LocalTime.of(16, 0), utc, Result.ACCEPT, Result.DENY, d));
            event(c, utc, d, "07:00", false);
            event(c, utc, d, "09:00", true);
            event(c, utc, d.plusDays(3), "09:00", true);
            event(c, utc, d.plusDays(3), "17:00", false);

            c = "S9 start == end, 05:00-05:00 UTC, filter created 2026-11-14";
            attach(new TimeFilter(LocalTime.of(5, 0), LocalTime.of(5, 0), utc, Result.ACCEPT, Result.DENY, d));
            event(c, utc, d, "03:00", null);
            event(c, utc, d, "06:00", null);
            event(c, utc, d.plusDays(2), "03:00", null);
            event(c, utc, d.plusDays(2), "06:00", null);

            c = "S10 workaround without the PR: two same-day filters, 22:00-end of day and 00:00-02:00 UTC,"
                    + " created 2026-11-14";
            attach(CompositeFilter.createFilters(new Filter[] {
                new TimeFilter(LocalTime.of(22, 0), LocalTime.MAX, utc, Result.ACCEPT, Result.NEUTRAL, d),
                new TimeFilter(LocalTime.MIN, LocalTime.of(2, 0), utc, Result.ACCEPT, Result.DENY, d)
            }));
            event(c, utc, d, "01:00", true);
            event(c, utc, d, "12:00", false);
            event(c, utc, d, "22:00", true);
            event(c, utc, d, "23:59:59.999", true);
            event(c, utc, d.plusDays(1), "00:00", true);
            event(c, utc, d.plusDays(4), "01:00", true);
            event(c, utc, d.plusDays(4), "02:00:00.001", false);
        }

        root.removeAppender("F");

        final String c11 = "S11 context-wide path (no event, fixed Clock), 22:00-02:00 UTC, filter created 2026-11-14";
        final TimeFilter clockFilter = overnight(utc, d);
        clock(c11, clockFilter, utc, d, "01:00", true);
        clock(c11, clockFilter, utc, d, "12:00", false);
        clock(c11, clockFilter, utc, d.plusDays(3), "01:00", true);

        ctx.stop();

        final String out = System.getProperty("repro.out");
        final List<String> written = Files.readAllLines(new File(out, "events.log").toPath(), StandardCharsets.UTF_8);
        int wrong = 0;
        String last = "";
        System.out.println("log4j-core " + LoggerContext.class.getPackage().getImplementationVersion());
        for (final String[] r : ROWS) {
            if (!r[0].equals(last)) {
                System.out.println();
                System.out.println(r[0]);
                last = r[0];
            }
            String got = r[4];
            if (got == null) {
                got = "dropped";
                for (final String line : written) {
                    if (line.endsWith(" " + r[3])) {
                        got = "written";
                    }
                }
            }
            final String verdict;
            if (r[2] == null) {
                verdict = "(no expectation)";
            } else if (r[2].equals(got)) {
                verdict = "ok";
            } else {
                verdict = "WRONG";
                wrong++;
            }
            System.out.println("  " + r[1] + " | expected " + (r[2] == null ? "-" : r[2]) + " | " + got + " | " + verdict);
        }
        System.out.println();
        System.out.println("wrong: " + wrong + " of " + ROWS.size() + " (events.log has " + written.size() + " lines)");
    }

    private static TimeFilter overnight(final ZoneId zone, final LocalDate created) {
        return new TimeFilter(LocalTime.of(22, 0), LocalTime.of(2, 0), zone, Result.ACCEPT, Result.DENY, created);
    }

    private static void attach(final Filter filter) {
        root.removeAppender("F");
        filter.start();
        root.addAppender(file, null, filter);
    }

    private static void event(
            final String scenario, final ZoneId zone, final LocalDate date, final String time, final Boolean written) {
        eventAt(scenario, ZonedDateTime.of(date, LocalTime.parse(time), zone), written);
    }

    private static void eventAt(final String scenario, final ZonedDateTime when, final Boolean written) {
        final String id = "event-" + (++seq);
        root.log(Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage(id))
                .setTimeMillis(when.toInstant().toEpochMilli())
                .build());
        ROWS.add(new String[] {scenario, label(when), expectation(written), id, null});
    }

    private static void clock(
            final String scenario,
            final TimeFilter filter,
            final ZoneId zone,
            final LocalDate date,
            final String time,
            final Boolean written) {
        final ZonedDateTime when = ZonedDateTime.of(date, LocalTime.parse(time), zone);
        FixedClock.now = when.toInstant().toEpochMilli();
        final Result result = filter.filter(null, Level.INFO, null, "message", (Object[]) null);
        ROWS.add(new String[] {
            scenario, label(when), expectation(written), "clock", result == Result.ACCEPT ? "written" : "dropped"
        });
    }

    private static String expectation(final Boolean written) {
        return written == null ? null : written ? "written" : "dropped";
    }

    private static String label(final ZonedDateTime when) {
        return when.toLocalDateTime() + " " + when.getOffset() + " " + when.getZone() + " ("
                + LocalDateTime.ofInstant(when.toInstant(), ZoneOffset.UTC) + "Z)";
    }
}
