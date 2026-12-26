import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.LoggerConfig;

public final class Additivity {

    public static void main(final String[] args) throws Exception {
        final File outdir = new File(System.getProperty("outdir"));
        System.out.println("log4j-core " + LoggerContext.class.getPackage().getImplementationVersion());

        LoggerContext context = Configurator.initialize("reporter", null, new File(args[0]).toURI());
        Configuration configuration = context.getConfiguration();
        System.out.println("reporter config: " + configuration.getClass().getSimpleName() + " from " + new File(args[0]).getName());
        for (final String name : new String[] {"my.package.here", "another.package.here"}) {
            final LoggerConfig loggerConfig = configuration.getLoggers().get(name);
            System.out.println("RESULT reporter " + name + " additive=" + (loggerConfig == null ? "no such logger" : loggerConfig.isAdditive()));
            LogManager.getLogger(name).info("from {}", name);
        }
        Configurator.shutdown(context);

        context = Configurator.initialize("runtime", null, new File(args[1]).toURI());
        configuration = context.getConfiguration();
        for (final String name : new String[] {"child.cut", "child.additive"}) {
            System.out.println("RESULT runtime " + name + " additive=" + configuration.getLoggers().get(name).isAdditive());
            LogManager.getLogger(name).info("event");
        }
        LogManager.getLogger("other").info("event");
        Configurator.shutdown(context);

        final List<String> root = Files.readAllLines(new File(outdir, "root-appender.log").toPath(), StandardCharsets.UTF_8);
        final List<String> child = Files.readAllLines(new File(outdir, "child-appender.log").toPath(), StandardCharsets.UTF_8);
        System.out.println("root-appender.log:  " + root);
        System.out.println("child-appender.log: " + child);
        final boolean honoured = !root.contains("child.cut event")
                && root.contains("child.additive event")
                && root.contains("other event")
                && child.contains("child.cut event")
                && child.contains("child.additive event");
        System.out.println("RESULT additivity=\"false\" on <Logger> " + (honoured ? "HONOURED" : "NOT HONOURED")
                + ": child.cut reached the root appender = " + root.contains("child.cut event"));
    }
}
