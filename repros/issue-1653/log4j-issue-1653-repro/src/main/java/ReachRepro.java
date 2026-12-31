import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.AbstractConfiguration;
import org.apache.logging.log4j.core.config.Configurator;

public class ReachRepro {

    private static final int EVENTS = 10;

    private static String failure = "none";

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        final String kind = args[1];
        final Path configs = Paths.get(args[2]).toAbsolutePath();
        final Path dir = Files.createTempDirectory(Paths.get(args[3]).toAbsolutePath(), "logs-");
        System.setProperty("repro.dir", dir.toString());
        final int expected;
        final String wanted;
        switch (scenario) {
            case "single-stop":
            case "double-stop":
            case "guarded-double-stop":
            case "remove-appender-twice":
                expected = EVENTS;
                wanted = "B after-";
                oneContext(scenario, configs.resolve("two-" + kind + ".xml"));
                break;
            case "shutdown-only":
                expected = 2 * EVENTS;
                wanted = " before-";
                shutdownOnly(configs.resolve("two-" + kind + ".xml"));
                break;
            case "reconfigure":
                expected = 2 * EVENTS;
                wanted = " after-";
                reconfigure(configs.resolve("two-" + kind + ".xml"));
                break;
            case "two-contexts-shutdown-twice":
                expected = EVENTS;
                wanted = "B after-";
                twoContexts(configs.resolve("ctx-a-" + kind + ".xml"), configs.resolve("ctx-b-" + kind + ".xml"));
                break;
            case "routing-idle-purge":
                expected = 27;
                wanted = " routed-";
                routing(configs.resolve("routing-" + kind + ".xml"));
                break;
            default:
                throw new IllegalArgumentException(scenario);
        }
        final List<String> lines = readLines(dir);
        final long found = lines.stream().filter(line -> line.contains(wanted)).count();
        System.out.println("RESULT scenario=" + scenario + " kind=" + kind + " "
                + (found == expected ? "OK" : "LOST") + " expected=" + expected + " found=" + found
                + " linesInFiles=" + lines.size() + " thrown=" + failure);
    }

    private static void oneContext(final String scenario, final Path config) {
        final LoggerContext context = Configurator.initialize("one", null, config.toUri().toString());
        final Logger a = context.getLogger("a");
        final Logger b = context.getLogger("b");
        log(a, "before-");
        log(b, "before-");
        final Appender first = context.getConfiguration().getAppender("A");
        switch (scenario) {
            case "single-stop":
                first.stop();
                break;
            case "double-stop":
                first.stop();
                first.stop();
                break;
            case "guarded-double-stop":
                if (first.isStarted()) {
                    first.stop();
                }
                if (first.isStarted()) {
                    first.stop();
                }
                break;
            default:
                final AbstractConfiguration configuration = (AbstractConfiguration) context.getConfiguration();
                configuration.removeAppender("A");
                configuration.removeAppender("A");
                break;
        }
        log(b, "after-");
        Configurator.shutdown(context);
    }

    private static void shutdownOnly(final Path config) {
        final LoggerContext context = Configurator.initialize("one", null, config.toUri().toString());
        log(context.getLogger("a"), "before-");
        log(context.getLogger("b"), "before-");
        LogManager.shutdown(context);
    }

    private static void reconfigure(final Path config) {
        final LoggerContext context = Configurator.initialize("one", null, config.toUri().toString());
        log(context.getLogger("a"), "before-");
        log(context.getLogger("b"), "before-");
        context.reconfigure();
        log(context.getLogger("a"), "after-");
        log(context.getLogger("b"), "after-");
        Configurator.shutdown(context);
    }

    private static void twoContexts(final Path configA, final Path configB) {
        final ClassLoader parent = ReachRepro.class.getClassLoader();
        final LoggerContext contextA =
                Configurator.initialize("ctx-a", new URLClassLoader(new URL[0], parent), configA.toUri().toString());
        final LoggerContext contextB =
                Configurator.initialize("ctx-b", new URLClassLoader(new URL[0], parent), configB.toUri().toString());
        if (contextA == contextB) {
            throw new IllegalStateException("one logger context for both configurations");
        }
        log(contextA.getLogger("app"), "before-");
        log(contextB.getLogger("app"), "before-");
        Configurator.shutdown(contextA);
        Configurator.shutdown(contextA);
        contextA.stop();
        log(contextB.getLogger("app"), "after-");
        Configurator.shutdown(contextB);
    }

    private static void routing(final Path config) throws InterruptedException {
        final LoggerContext context = Configurator.initialize("one", null, config.toUri().toString());
        final Logger logger = context.getLogger("app");
        ThreadContext.put("key", "a");
        logger.info("routed-first");
        ThreadContext.put("key", "b");
        for (int i = 0; i < 16; i++) {
            logger.info("routed-{}", i);
            Thread.sleep(250);
        }
        ThreadContext.put("key", "a");
        for (int i = 0; i < 5; i++) {
            logger.info("routed-again-{}", i);
        }
        ThreadContext.put("key", "b");
        for (int i = 0; i < 5; i++) {
            logger.info("routed-again-{}", i);
        }
        Configurator.shutdown(context);
    }

    private static void log(final Logger logger, final String prefix) {
        for (int i = 0; i < EVENTS; i++) {
            try {
                logger.info(prefix + i);
            } catch (final RuntimeException e) {
                failure = e.toString().replace(' ', '_');
            }
        }
    }

    private static List<String> readLines(final Path dir) throws Exception {
        final List<String> lines = new ArrayList<>();
        final List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.sorted().collect(Collectors.toList());
        }
        for (final Path file : files) {
            final File asFile = file.toFile();
            if (asFile.isFile()) {
                lines.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
            }
        }
        return lines;
    }
}
