import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;

public class NoDesktopRepro {
    public static void main(final String[] args) throws Exception {
        System.out.println("CHECK java.desktop present=" + ModuleLayer.boot().findModule("java.desktop").isPresent());
        final LoggerContext context;
        final Logger logger;
        try {
            logger = LogManager.getLogger("workout");
            context = (LoggerContext) LogManager.getContext(false);
            System.out.println("CHECK Log4j Core starts=ok, configuration=" + MicrometerRepro.describe(context.getConfiguration()));
        } catch (final Throwable t) {
            System.out.println("CHECK Log4j Core starts=" + t);
            return;
        }
        logger.info("a1");
        try {
            System.out.println("CHECK LoggerContext.class.getMethods()=" + LoggerContext.class.getMethods().length + " methods");
        } catch (final Throwable t) {
            System.out.println("CHECK LoggerContext.class.getMethods()=" + t);
        }
        try {
            context.setConfigLocation(new File(args[0]).toURI());
            System.out.println("CHECK reconfiguration=ok, configuration=" + MicrometerRepro.describe(context.getConfiguration()));
        } catch (final Throwable t) {
            System.out.println("CHECK reconfiguration=" + t);
        }
        logger.info("b1");
        final List<String> events = new ArrayList<>();
        try {
            MicrometerRepro.Direct.register(context, events);
            System.out.println("CHECK addPropertyChangeListener=ok");
        } catch (final Throwable t) {
            System.out.println("CHECK addPropertyChangeListener=" + t);
        }
        logger.info("c1");
        LogManager.shutdown();
    }
}
