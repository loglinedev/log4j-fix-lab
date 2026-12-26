import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;
import org.apache.logging.log4j.core.util.CronExpression;

public class CronRepro {
    public static void main(final String[] args) throws Exception {
        final SimpleDateFormat utcFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        System.out.println("default zone " + TimeZone.getDefault().getID() + ", started "
                + utcFormat.format(new Date()));
        final long minDate = CronExpression.MIN_DATE.getTime();
        System.out.println((minDate == 0 ? "PASS" : "FAIL") + " MIN_DATE is the epoch: " + minDate + " ms ("
                + utcFormat.format(CronExpression.MIN_DATE) + ")");
        final TimeZone utc = TimeZone.getTimeZone("UTC");
        final CronExpression daily = new CronExpression("0 0 0 * * ?");
        daily.setTimeZone(utc);
        final Calendar target = Calendar.getInstance(utc);
        target.clear();
        target.set(1970, Calendar.JANUARY, 2, 6, 0, 0);
        final Date previous = daily.getPrevFireTime(target.getTime());
        final boolean ok = previous != null && previous.getTime() == 86_400_000L;
        System.out.println((ok ? "PASS" : "FAIL") + " previous fire time before 1970-01-02T06:00:00Z: "
                + (previous == null ? "null" : utcFormat.format(previous)));
        final Date[] atEpoch = new Date[1];
        final boolean[] finished = new boolean[1];
        final Thread worker = new Thread(() -> {
            try {
                atEpoch[0] = new CronExpression("0 0 0 ? * SUN").getPrevFireTime(new Date(0));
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
        System.out.println((finished[0] && millis < 1000 ? "PASS" : "FAIL")
                + " previous fire time at the epoch returns promptly: "
                + (finished[0] ? atEpoch[0] + " in " + millis + " ms" : "still running after " + millis + " ms"));
        System.exit(0);
    }
}
