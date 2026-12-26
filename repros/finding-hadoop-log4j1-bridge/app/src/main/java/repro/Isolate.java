package repro;

import java.io.File;
import java.nio.file.Files;
import java.util.Properties;

public final class Isolate {

    public static void main(String[] args) throws Exception {
        String variant = args[0];
        File dir = new File(args[1]);
        dir.mkdirs();
        File out = new File(dir, variant + ".log");
        out.delete();
        org.slf4j.Logger slf4j = null;
        org.apache.log4j.Logger log4j1 = null;
        if (variant.startsWith("slf4j-first")) {
            slf4j = org.slf4j.LoggerFactory.getLogger("repro.isolate");
            slf4j.isDebugEnabled();
        }
        if (variant.startsWith("log4j1-first")) {
            log4j1 = org.apache.log4j.Logger.getLogger("repro.isolate");
            log4j1.isDebugEnabled();
        }
        Properties props = new Properties();
        props.setProperty("log4j.rootLogger", "DEBUG,F");
        props.setProperty("log4j.appender.F", "org.apache.log4j.FileAppender");
        props.setProperty("log4j.appender.F.File", out.getAbsolutePath());
        props.setProperty("log4j.appender.F.layout", "org.apache.log4j.PatternLayout");
        props.setProperty("log4j.appender.F.layout.ConversionPattern", "%p %c: %m%n");
        if (variant.endsWith("reset")) {
            org.apache.log4j.LogManager.resetConfiguration();
        }
        org.apache.log4j.PropertyConfigurator.configure(props);
        if (slf4j == null) {
            slf4j = org.slf4j.LoggerFactory.getLogger("repro.isolate");
        }
        if (log4j1 == null) {
            log4j1 = org.apache.log4j.Logger.getLogger("repro.isolate");
        }
        boolean slf4jDebug = slf4j.isDebugEnabled();
        boolean log4j1Debug = log4j1.isDebugEnabled();
        slf4j.debug("via-slf4j");
        log4j1.debug("via-log4j1");
        String text = out.exists() ? new String(Files.readAllBytes(out.toPath())) : "<missing>";
        System.out.println("ISOLATE " + variant + " slf4jDebug=" + slf4jDebug + " log4j1Debug=" + log4j1Debug
                + " slf4jLineOnDisk=" + text.contains("via-slf4j") + " log4j1LineOnDisk=" + text.contains("via-log4j1"));
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }
}
