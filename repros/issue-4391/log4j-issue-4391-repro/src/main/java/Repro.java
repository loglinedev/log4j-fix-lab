import java.util.Set;
import java.util.TreeSet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Repro {
    public static void main(final String[] args) throws InterruptedException {
        final Logger logger = LogManager.getLogger(Repro.class);
        for (int i = 0; i < 40; i++) {
            logger.info("line {} padding padding padding padding padding padding", i);
        }
        Thread.sleep(3000);
        final Set<String> names = new TreeSet<>();
        for (final Thread thread : Thread.getAllStackTraces().keySet()) {
            if (!thread.isDaemon() && thread.isAlive() && thread.getName().contains("RollingFileManager")) {
                names.add(thread.getName());
            }
        }
        System.out.println("RollingFileManager non-daemon threads 3 s after the last rollover=" + names.size());
        System.out.println("first names=" + names.stream().limit(3).collect(java.util.stream.Collectors.toList()));
        System.out.println("main returning");
    }
}
