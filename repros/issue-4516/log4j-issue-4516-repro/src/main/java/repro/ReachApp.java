package repro;

import org.apache.log4j.LogManager;
import org.apache.log4j.Logger;
import org.apache.log4j.PropertyConfigurator;
import org.apache.log4j.xml.DOMConfigurator;

public final class ReachApp {

    public static void main(final String[] args) {
        final int events = Integer.parseInt(args[0]);
        if (args.length == 3 && "dom".equals(args[1])) {
            DOMConfigurator.configure(args[2]);
        } else if (args.length == 3 && "properties".equals(args[1])) {
            PropertyConfigurator.configure(args[2]);
        }
        final Logger logger = Logger.getLogger("repro.App");
        for (int i = 0; i < events; i++) {
            logger.info("event " + i);
        }
        LogManager.shutdown();
    }

    private ReachApp() {}
}
