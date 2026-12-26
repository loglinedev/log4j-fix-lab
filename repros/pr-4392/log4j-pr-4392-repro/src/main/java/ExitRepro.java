import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class ExitRepro {
    public static void main(final String[] args) {
        final int lines = Integer.parseInt(args[0]);
        final Logger logger = LogManager.getLogger(ExitRepro.class);
        final StringBuilder padding = new StringBuilder();
        for (int i = 0; i < Integer.parseInt(args[1]); i++) {
            padding.append((char) ('a' + (i * 7 + i / 13) % 26));
        }
        for (int i = 0; i < lines; i++) {
            logger.info("line {} {}", i, padding);
        }
        final File[] archives = new File(System.getProperty("logdir")).listFiles((dir, name) -> name.endsWith(".gz"));
        System.out.println("archives at return=" + (archives == null ? 0 : archives.length));
        final List<String> alive = new ArrayList<>();
        for (final Thread thread : Thread.getAllStackTraces().keySet()) {
            if (!thread.isDaemon() && thread.isAlive() && thread != Thread.currentThread()
                    && !"DestroyJavaVM".equals(thread.getName())) {
                alive.add(thread.getName());
            }
        }
        System.out.println("non-daemon threads at return=" + alive);
        System.out.println("main returning at " + System.currentTimeMillis());
    }
}
