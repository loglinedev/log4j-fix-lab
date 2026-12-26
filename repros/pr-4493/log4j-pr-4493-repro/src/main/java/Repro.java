import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.AbstractConfiguration;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationFactory;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Reconfigurable;
import org.apache.logging.log4j.core.config.composite.CompositeConfiguration;

public class Repro {

    static final File BASE = new File("base.xml");
    static final File OVERLAY = new File("overlay.xml");

    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        Class<?> expected = ReloadingMarkConfiguration.class;
        LoggerContext ctx;
        switch (scenario) {
            case "P1":
                ctx = start(composite(direct(BASE, true), direct(OVERLAY, true)));
                break;
            case "P2":
                expected = SetupMarkConfiguration.class;
                ctx = start(composite(direct(BASE, false), direct(OVERLAY, false)));
                break;
            case "P3": {
                MarkFactory factory = new MarkFactory(true);
                ConfigurationFactory.setConfigurationFactory(factory);
                ctx = start(composite(fromFactory(factory, BASE), fromFactory(factory, OVERLAY)));
                break;
            }
            case "P4": {
                expected = SetupMarkConfiguration.class;
                MarkFactory factory = new MarkFactory(false);
                ConfigurationFactory.setConfigurationFactory(factory);
                ctx = start(composite(fromFactory(factory, BASE), fromFactory(factory, OVERLAY)));
                break;
            }
            case "P5":
                expected = null;
                System.setProperty("log4j2.configurationFile", BASE.getAbsolutePath() + "," + OVERLAY.getAbsolutePath());
                ctx = new LoggerContext("P5");
                ctx.start();
                break;
            case "P6": {
                expected = null;
                File props = new File("second.properties");
                Files.write(props.toPath(), ("status = warn\nname = props\nlogger.p.name = from.xml\nlogger.p.level = debug\n"
                                + "rootLogger.level = info\n")
                        .getBytes(StandardCharsets.UTF_8));
                System.setProperty("log4j2.configurationFile", BASE.getAbsolutePath() + "," + props.getAbsolutePath());
                ctx = new LoggerContext("P6");
                ctx.start();
                report(scenario + " initial", ctx, expected);
                rewrite(props, "logger.p.level = debug", "logger.p.level = warn");
                reload(scenario + " after second.properties was edited", ctx, expected);
                ctx.stop();
                return;
            }
            case "P7":
                ctx = start(composite(direct(BASE, true), direct(OVERLAY, true)));
                report(scenario + " initial", ctx, expected);
                Files.delete(OVERLAY.toPath());
                reload(scenario + " after overlay.xml was deleted", ctx, expected);
                Configurator.shutdown(ctx);
                return;
            case "P10":
            case "P11": {
                expected = null;
                System.setProperty("log4j2.configurationFile", BASE.getAbsolutePath() + "," + OVERLAY.getAbsolutePath());
                ctx = new LoggerContext(scenario);
                ctx.start();
                report(scenario + " initial", ctx, expected);
                if ("P10".equals(scenario)) {
                    Files.delete(OVERLAY.toPath());
                    reload(scenario + " after overlay.xml was deleted", ctx, expected);
                } else {
                    Files.write(OVERLAY.toPath(), "this is not XML".getBytes(StandardCharsets.UTF_8));
                    OVERLAY.setLastModified(OVERLAY.lastModified() + 5000);
                    reload(scenario + " after overlay.xml stopped being XML", ctx, expected);
                }
                Files.write(OVERLAY.toPath(), Files.readAllBytes(new File("overlay.orig").toPath()));
                OVERLAY.setLastModified(OVERLAY.lastModified() + 10000);
                reload(scenario + " after overlay.xml was put back", ctx, expected);
                ctx.stop();
                return;
            }
            case "P8":
                ctx = start(composite(stream(BASE), stream(OVERLAY)));
                break;
            case "P9":
                ctx = start(direct(BASE, true));
                break;
            case "P12":
                expected = SetupMarkConfiguration.class;
                ctx = start(composite(
                        new SetupMarkConfiguration(
                                null, new ConfigurationSource(new ByteArrayInputStream(Files.readAllBytes(BASE.toPath())))),
                        new SetupMarkConfiguration(
                                null,
                                new ConfigurationSource(new ByteArrayInputStream(Files.readAllBytes(OVERLAY.toPath()))))));
                break;
            default:
                throw new IllegalArgumentException(scenario);
        }
        report(scenario + " initial", ctx, expected);
        rewrite(OVERLAY, "level=\"debug\"", "level=\"warn\"");
        reload(scenario + " after overlay.xml was edited", ctx, expected);
        ctx.stop();
    }

    static LoggerContext start(Configuration configuration) {
        return Configurator.initialize(Repro.class.getClassLoader(), configuration);
    }

    static Configuration composite(AbstractConfiguration first, AbstractConfiguration second) {
        return new CompositeConfiguration(Arrays.asList(first, second));
    }

    static AbstractConfiguration direct(File file, boolean reloading) throws Exception {
        ConfigurationSource source = new ConfigurationSource(new FileInputStream(file), file);
        return reloading ? new ReloadingMarkConfiguration(null, source) : new SetupMarkConfiguration(null, source);
    }

    static AbstractConfiguration fromFactory(ConfigurationFactory factory, File file) {
        return (AbstractConfiguration) factory.getConfiguration(null, file.getName(), file.toURI());
    }

    static AbstractConfiguration stream(File file) throws Exception {
        return new ReloadingMarkConfiguration(
                null, new ConfigurationSource(new ByteArrayInputStream(Files.readAllBytes(file.toPath()))));
    }

    static void rewrite(File file, String from, String to) throws Exception {
        String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        Files.write(file.toPath(), text.replace(from, to).getBytes(StandardCharsets.UTF_8));
        file.setLastModified(file.lastModified() + 5000);
    }

    static void reload(String label, LoggerContext ctx, Class<?> expected) throws Exception {
        Configuration before = ctx.getConfiguration();
        String thrown = "nothing";
        try {
            ctx.onChange((Reconfigurable) before);
        } catch (Throwable t) {
            thrown = t.getClass().getName();
        }
        System.out.println("  thrown: " + thrown + " | active configuration replaced: " + (ctx.getConfiguration() != before));
        report(label, ctx, expected);
    }

    static void report(String label, LoggerContext ctx, Class<?> expected) throws Exception {
        Configuration active = ctx.getConfiguration();
        List<String> children = new ArrayList<>();
        if (active instanceof CompositeConfiguration) {
            Field field = CompositeConfiguration.class.getDeclaredField("configurations");
            field.setAccessible(true);
            for (Object child : (List<?>) field.get(active)) {
                children.add(child.getClass().getSimpleName());
            }
        } else {
            children.add(active.getClass().getSimpleName());
        }
        boolean trace = ctx.getLogger("from.setup").isTraceEnabled();
        boolean classKept = true;
        if (expected != null) {
            for (String child : children) {
                classKept &= child.equals(expected.getSimpleName());
            }
        }
        boolean ok = expected == null || (classKept && trace);
        System.out.println((ok ? "PASS " : "FAIL ") + label + ": children=" + children + " from.setup.trace=" + trace
                + " programmatic=" + active.getLoggers().containsKey("programmatic") + " from.xml.level="
                + ctx.getLogger("from.xml").getLevel() + " loggers=" + new TreeSet<>(active.getLoggers().keySet()));
    }
}
