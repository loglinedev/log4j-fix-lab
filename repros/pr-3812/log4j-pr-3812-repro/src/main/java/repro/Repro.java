package repro;

import org.apache.log4j.AppenderSkeleton;
import org.apache.log4j.spi.LoggingEvent;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;

public final class Repro {

    static final class CoreCounting extends AbstractAppender {
        int events;

        CoreCounting() {
            super("CoreCounting", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(final LogEvent event) {
            events++;
        }
    }

    public static final class V1Counting extends AppenderSkeleton {
        int events;

        @Override
        protected void append(final LoggingEvent event) {
            events++;
        }

        @Override
        public void close() {}

        @Override
        public boolean requiresLayout() {
            return false;
        }
    }

    public static void main(final String[] args) {
        final String scenario = args[0];
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        String result;
        if (scenario.equals("issue-3667")) {
            final Logger logger = (Logger) LogManager.getLogger(Repro.class);
            final CoreCounting appender = new CoreCounting();
            logger.addAppender(appender);
            logger.setLevel(Level.INFO);
            appender.start();
            logger.info("Initializing Log4j 1.2 API...");
            org.apache.log4j.LogManager.getLogger("org.example.OtherClass");
            logger.info("Log4j 1.2 API initialized.");
            result = "events recorded=" + appender.events + " (issue expects 2)";
        } else if (scenario.equals("issue-3667-configurator")) {
            final Logger logger = (Logger) LogManager.getLogger(Repro.class);
            final CoreCounting appender = new CoreCounting();
            logger.addAppender(appender);
            Configurator.setLevel(logger, Level.INFO);
            appender.start();
            logger.info("Initializing Log4j 1.2 API...");
            org.apache.log4j.LogManager.getLogger("org.example.OtherClass");
            logger.info("Log4j 1.2 API initialized.");
            result = "events recorded=" + appender.events + " (2 expected)";
        } else if (scenario.equals("first-touch-config")) {
            final boolean before = context.getConfiguration().getLoggers().containsKey("root");
            org.apache.log4j.LogManager.getLogger("org.example.OtherClass");
            final LoggerConfig after = context.getConfiguration().getLoggers().get("root");
            result = "LoggerConfig named 'root' before=" + before + " after="
                    + (after == null ? "absent" : "present at " + after.getLevel());
        } else if (scenario.equals("set-level")) {
            org.apache.log4j.Logger.getLogger("repro.a").setLevel(org.apache.log4j.Level.DEBUG);
            result = "v1 setLevel(DEBUG): Log4j 2 logger repro.a debug enabled="
                    + LogManager.getLogger("repro.a").isDebugEnabled();
        } else if (scenario.equals("add-appender")) {
            final V1Counting appender = new V1Counting();
            final org.apache.log4j.Logger logger = org.apache.log4j.Logger.getLogger("repro.a");
            logger.addAppender(appender);
            logger.info("one");
            result = "v1 addAppender then info: events in the v1 appender=" + appender.events;
        } else if (scenario.equals("set-additivity")) {
            final boolean before = ((Logger) LogManager.getLogger("repro.a")).isAdditive();
            org.apache.log4j.Logger.getLogger("repro.a").setAdditivity(!before);
            result = "v1 setAdditivity(" + !before + "): Log4j 2 logger repro.a additive before=" + before + " after="
                    + ((Logger) LogManager.getLogger("repro.a")).isAdditive();
        } else if (scenario.equals("reset-configuration")) {
            Configurator.setLevel("repro.a", Level.DEBUG);
            org.apache.log4j.LogManager.resetConfiguration();
            result = "Configurator DEBUG on repro.a, then v1 resetConfiguration(): debug enabled="
                    + LogManager.getLogger("repro.a").isDebugEnabled() + " context started=" + context.isStarted();
        } else if (scenario.equals("shutdown")) {
            org.apache.log4j.LogManager.shutdown();
            result = "v1 shutdown(): context started=" + context.isStarted() + " info enabled="
                    + LogManager.getLogger("repro.a").isInfoEnabled();
        } else if (scenario.equals("category-shutdown")) {
            org.apache.log4j.Category.shutdown();
            result = "v1 Category.shutdown(): context started=" + context.isStarted();
        } else if (scenario.equals("repository-shutdown")) {
            org.apache.log4j.LogManager.getLoggerRepository().shutdown();
            result = "v1 LoggerRepository.shutdown(): context started=" + context.isStarted();
        } else if (scenario.equals("basic-reset-configuration")) {
            Configurator.setLevel("repro.a", Level.DEBUG);
            org.apache.log4j.BasicConfigurator.resetConfiguration();
            result = "Configurator DEBUG on repro.a, then v1 BasicConfigurator.resetConfiguration(): debug enabled="
                    + LogManager.getLogger("repro.a").isDebugEnabled() + " context started=" + context.isStarted();
        } else if (scenario.equals("basic-configure")) {
            Configurator.setLevel("repro.a", Level.DEBUG);
            org.apache.log4j.BasicConfigurator.configure();
            result = "Configurator DEBUG on repro.a, then v1 BasicConfigurator.configure(): debug enabled="
                    + LogManager.getLogger("repro.a").isDebugEnabled();
        } else {
            result = "unknown scenario";
        }
        System.out.println("RESULT " + scenario + " | " + result);
    }
}
