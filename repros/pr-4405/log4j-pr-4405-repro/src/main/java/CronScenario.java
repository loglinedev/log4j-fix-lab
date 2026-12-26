import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;
import org.apache.logging.log4j.core.util.CronExpression;

public class CronScenario {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final long HOUR = 3_600_000L;
    private static int failures;

    public static void main(final String[] args) throws Exception {
        final Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(40_000);
            } catch (final InterruptedException e) {
                return;
            }
            System.out.println("FAIL watchdog: still running after 40 s");
            Runtime.getRuntime().halt(3);
        });
        watchdog.setDaemon(true);
        watchdog.start();

        System.out.println("default zone " + TimeZone.getDefault().getID() + " (offset "
                + TimeZone.getDefault().getRawOffset() / 60_000 + " min), JVM started " + utc(new Date())
                + ", log4j-core " + CronExpression.class.getPackage().getImplementationVersion());
        final long minDate = CronExpression.MIN_DATE.getTime();
        report(minDate == 0, "MIN_DATE is the epoch", "0 ms", minDate + " ms (" + utc(CronExpression.MIN_DATE) + ")");
        report(CronExpression.MIN_CAL.getTimeInMillis() == 0, "MIN_CAL is the epoch", "0 ms",
                CronExpression.MIN_CAL.getTimeInMillis() + " ms");

        previous("hourly, before 1970-01-01T00:30:00Z (the fire time is the epoch itself)", "0 0 * * * ?", HOUR / 2, 0L);
        previous("hourly, before 1970-01-01T01:30:00Z", "0 0 * * * ?", HOUR + HOUR / 2, HOUR);
        previous("hourly, before 1970-01-01T06:30:00Z", "0 0 * * * ?", 6 * HOUR + HOUR / 2, 6 * HOUR);
        previous("hourly, before 1970-01-01T12:30:00Z", "0 0 * * * ?", 12 * HOUR + HOUR / 2, 12 * HOUR);
        previous("daily, before 1970-01-02T06:00:00Z (the call of the unit test)", "0 0 0 * * ?", 30 * HOUR, 24 * HOUR);
        previous("daily, before 1970-01-03T06:00:00Z (control, two days after the epoch)", "0 0 0 * * ?", 54 * HOUR, 48 * HOUR);
        previous("daily, before 2026-07-28T06:00:00Z (control, a present-day date)", "0 0 0 * * ?",
                1_785_218_400_000L, 1_785_196_800_000L);
        atEpoch();

        System.out.println("failures=" + failures);
        System.exit(0);
    }

    private static void previous(final String name, final String schedule, final long before, final long expected)
            throws Exception {
        final CronExpression cron = new CronExpression(schedule);
        cron.setTimeZone(UTC);
        final Date previous = cron.getPrevFireTime(new Date(before));
        report(previous != null && previous.getTime() == expected, "previous fire time, " + name,
                utc(new Date(expected)), previous == null ? "null" : utc(previous));
    }

    private static void atEpoch() throws Exception {
        final Date[] result = new Date[1];
        final boolean[] finished = new boolean[1];
        final Thread worker = new Thread(() -> {
            try {
                final CronExpression weekly = new CronExpression("0 0 0 ? * SUN");
                weekly.setTimeZone(UTC);
                result[0] = weekly.getPrevFireTime(new Date(0));
                finished[0] = true;
            } catch (final Exception e) {
                System.out.println("exception " + e);
            }
        });
        worker.setDaemon(true);
        final long start = System.nanoTime();
        worker.start();
        worker.join(10_000);
        final long millis = (System.nanoTime() - start) / 1_000_000;
        report(finished[0] && result[0] == null && millis < 1000,
                "previous fire time before the epoch itself (new Date(0)), weekly", "null in under 1000 ms",
                finished[0] ? (result[0] == null ? "null" : utc(result[0])) + " in " + millis + " ms"
                        : "still running after " + millis + " ms");
    }

    private static void report(final boolean ok, final String name, final String expected, final String observed) {
        if (!ok) {
            failures++;
        }
        System.out.println((ok ? "PASS " : "FAIL ") + name + ": expected " + expected + ", observed " + observed);
    }

    private static String utc(final Date date) {
        final SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        format.setTimeZone(UTC);
        return format.format(date);
    }
}
