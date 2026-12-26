import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.management.ManagementFactory;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;

/** A second LoggerContext re-runs OnStartupTriggeringPolicy on a file this JVM created. */
public class Log4jRepro {
    public static void main(String[] args) throws Exception {
        final long jvmStart = ManagementFactory.getRuntimeMXBean().getStartTime();
        final Logger log = LogManager.getLogger(Log4jRepro.class);
        log.info("written by the first LoggerContext");
        final Path file = Paths.get(System.getProperty("log.file"));
        final long created =
                Files.readAttributes(file, BasicFileAttributes.class).creationTime().toMillis();

        // A classloader whose parent is the platform loader gets its own LoggerContext.
        final ClassLoader isolated =
                new URLClassLoader(new URL[0], ClassLoader.getPlatformClassLoader());
        LogManager.getContext(isolated, false);
        log.info("written after the second LoggerContext started");

        System.out.println(
                jvmStart + "\t" + created + "\t" + (Math.round(created / 1000d) * 1000 < jvmStart)
                        + "\t" + Files.exists(Paths.get(file + ".1")));
    }
}
