package repro;

import java.io.File;
import java.nio.file.Files;
import java.util.Properties;
import org.apache.log4j.AppenderSkeleton;
import org.apache.log4j.BasicConfigurator;
import org.apache.log4j.Level;
import org.apache.log4j.LogManager;
import org.apache.log4j.Logger;
import org.apache.log4j.PropertyConfigurator;
import org.apache.log4j.spi.LoggingEvent;

public final class Repro {

    public static final class CountingAppender extends AppenderSkeleton {
        static int events;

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

    private static Properties fileAtDebug(final File out, final boolean resetKey) {
        final Properties props = new Properties();
        if (resetKey) {
            props.setProperty("log4j.reset", "true");
        }
        props.setProperty("log4j.rootLogger", "DEBUG,F");
        props.setProperty("log4j.appender.F", "org.apache.log4j.FileAppender");
        props.setProperty("log4j.appender.F.File", out.getAbsolutePath());
        props.setProperty("log4j.appender.F.layout", "org.apache.log4j.PatternLayout");
        props.setProperty("log4j.appender.F.layout.ConversionPattern", "%p %c: %m%n");
        return props;
    }

    private static String onDisk(final File out, final String needle) throws Exception {
        return String.valueOf(out.exists() && new String(Files.readAllBytes(out.toPath())).contains(needle));
    }

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        final File out = new File(args[1], scenario + ".log");
        out.delete();
        final Logger early = Logger.getLogger("repro.early");
        final boolean errorBefore = early.isEnabledFor(Level.ERROR);
        String result;
        if (scenario.equals("reset-then-configure")) {
            LogManager.resetConfiguration();
            PropertyConfigurator.configure(fileAtDebug(out, false));
            early.debug("early-logger-line");
            Logger.getLogger("repro.late").debug("late-logger-line");
            result = "early debug enabled=" + early.isDebugEnabled() + " early line on disk=" + onDisk(out, "early-logger-line")
                    + " late line on disk=" + onDisk(out, "late-logger-line");
        } else if (scenario.equals("basic-reset-then-configure")) {
            BasicConfigurator.resetConfiguration();
            PropertyConfigurator.configure(fileAtDebug(out, false));
            early.debug("early-logger-line");
            result = "early debug enabled=" + early.isDebugEnabled() + " early line on disk=" + onDisk(out, "early-logger-line");
        } else if (scenario.equals("reset-key-in-properties")) {
            PropertyConfigurator.configure(fileAtDebug(out, true));
            early.debug("early-logger-line");
            Logger.getLogger("repro.late").debug("late-logger-line");
            result = "early debug enabled=" + early.isDebugEnabled() + " early line on disk=" + onDisk(out, "early-logger-line")
                    + " late line on disk=" + onDisk(out, "late-logger-line");
        } else if (scenario.equals("reset-then-appender-in-code")) {
            LogManager.resetConfiguration();
            BasicConfigurator.configure(new CountingAppender());
            early.debug("early-logger-debug-line");
            final int afterDebug = CountingAppender.events;
            early.error("early-logger-error-line");
            result = "early debug enabled=" + early.isDebugEnabled() + " debug events at the appender=" + afterDebug
                    + " error events at the appender=" + (CountingAppender.events - afterDebug);
        } else if (scenario.equals("reset-only")) {
            LogManager.resetConfiguration();
            result = "early error enabled before=" + errorBefore + " after=" + early.isEnabledFor(Level.ERROR)
                    + " early debug enabled after=" + early.isDebugEnabled();
        } else if (scenario.equals("reset-twice-then-configure")) {
            LogManager.resetConfiguration();
            LogManager.resetConfiguration();
            PropertyConfigurator.configure(fileAtDebug(out, false));
            early.debug("early-logger-line");
            result = "early debug enabled=" + early.isDebugEnabled() + " early line on disk=" + onDisk(out, "early-logger-line");
        } else {
            throw new IllegalArgumentException(scenario);
        }
        System.out.println("RESULT " + scenario + " | " + result);
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }
}
