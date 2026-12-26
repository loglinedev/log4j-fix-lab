import java.text.SimpleDateFormat;
import java.util.Date;
import org.apache.logging.log4j.core.util.CronExpression;

public final class PrevFire {

    public static void main(final String[] args) throws Exception {
        final CronExpression cron = new CronExpression("* * * * * ?");
        final long fire = System.currentTimeMillis() / 1000 * 1000;
        final SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss.SSS");
        final StringBuilder sig = new StringBuilder("SIG PREVFIRE");
        for (final long late : new long[] {0, 1, 50, 999}) {
            final Date prev = cron.getPrevFireTime(new Date(fire + late));
            final long delta = prev.getTime() - fire;
            System.out.println("getPrevFireTime(fire + " + late + " ms) = fire " + (delta == 0 ? "+ 0" : "- " + -delta) + " ms   (fire=" + f.format(new Date(fire)) + ", result=" + f.format(prev) + ")");
            sig.append(" late").append(late).append("ms=").append(delta == 0 ? "FIRE-ITSELF" : "fire" + delta);
        }
        System.out.println(sig);
    }
}
