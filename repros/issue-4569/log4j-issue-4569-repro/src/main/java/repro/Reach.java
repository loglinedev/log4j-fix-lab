package repro;

import java.util.Properties;
import org.apache.log4j.BasicConfigurator;
import org.apache.log4j.LogManager;
import org.apache.log4j.Logger;
import org.apache.log4j.PropertyConfigurator;
import org.apache.log4j.xml.DOMConfigurator;

public final class Reach {

    public static void main(final String[] args) {
        final String scenario = args[0];
        final String config = args.length > 1 ? args[1] : null;
        if (scenario.equals("reporter")) {
            final Logger early = Logger.getLogger("early");
            LogManager.resetConfiguration();
            final Properties props = new Properties();
            props.setProperty("log4j.rootLogger", "DEBUG, A");
            props.setProperty("log4j.appender.A", "org.apache.log4j.ConsoleAppender");
            props.setProperty("log4j.appender.A.layout", "org.apache.log4j.SimpleLayout");
            PropertyConfigurator.configure(props);
            early.debug("lost");
            System.out.println("STATE early.isDebugEnabled()=" + early.isDebugEnabled());
            return;
        }
        final Logger early = Logger.getLogger("repro.early");
        if (scenario.equals("reset-configure")) {
            LogManager.resetConfiguration();
            PropertyConfigurator.configure(config);
        } else if (scenario.equals("basic-reset-configure")) {
            BasicConfigurator.resetConfiguration();
            PropertyConfigurator.configure(config);
        } else if (scenario.equals("configure")) {
            PropertyConfigurator.configure(config);
        } else if (scenario.equals("reset-dom-configure")) {
            LogManager.resetConfiguration();
            DOMConfigurator.configure(config);
        } else if (scenario.equals("reset-only")) {
            LogManager.resetConfiguration();
        } else if (scenario.equals("reset-configure-refetch")) {
            LogManager.resetConfiguration();
            PropertyConfigurator.configure(config);
            Logger.getLogger("repro.early").debug("refetched-line");
        } else if (!scenario.equals("none")) {
            throw new IllegalArgumentException(scenario);
        }
        early.debug("early-line");
        Logger.getLogger("repro.late").debug("late-line");
        System.out.println("STATE early.isDebugEnabled()=" + early.isDebugEnabled());
    }
}
