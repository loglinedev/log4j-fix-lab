import java.util.LinkedHashSet;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Repro {
    public static void main(final String[] args) {
        final String scenario = args[0];
        System.setProperty("log4j2.configurationFile", scenario + ".xml");
        System.setProperty("log4j2.scriptEnableLanguages", "groovy,nashorn,javascript");
        try {
            final Logger logger = LogManager.getLogger("app");
            logger.info("first");
            logger.info("second");
            System.out.println("RESULT " + scenario + ": completed, no error");
        } catch (final StackOverflowError e) {
            final Set<String> frames = new LinkedHashSet<>();
            for (final StackTraceElement f : e.getStackTrace()) {
                if (f.getClassName().startsWith("org.apache.logging.log4j")) {
                    frames.add(f.getClassName() + "." + f.getMethodName());
                }
                if (frames.size() == 8) {
                    break;
                }
            }
            System.out.println("RESULT " + scenario + ": StackOverflowError, log4j frames in the loop: " + frames);
        } catch (final Throwable t) {
            System.out.println("RESULT " + scenario + ": " + t);
        }
    }
}
