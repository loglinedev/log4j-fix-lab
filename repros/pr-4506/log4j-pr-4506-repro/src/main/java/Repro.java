import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;

public class Repro {
    private static long ms(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }

    public static void main(String[] args) throws Exception {
        long t0 = System.nanoTime();
        LogManager.getLogger("test");
        long first = ms(t0);
        long t1 = System.nanoTime();
        LogManager.getLogger("test2");
        System.out.println("first getLogger " + first + " ms, second getLogger " + ms(t1) + " ms");
        LoggerContext ctx = LoggerContext.getContext(false);
        System.out.println("${hostName} = "
                + ctx.getConfiguration().getStrSubstitutor().replace("${hostName}")
                + ", configuration " + ctx.getConfiguration().getClass().getSimpleName());
        if (args.length > 0 && args[0].equals("reconfigure")) {
            Thread.sleep(5500);
            long t2 = System.nanoTime();
            ctx.reconfigure();
            System.out.println("reconfigure after 5.5 s " + ms(t2) + " ms");
        }
    }
}
