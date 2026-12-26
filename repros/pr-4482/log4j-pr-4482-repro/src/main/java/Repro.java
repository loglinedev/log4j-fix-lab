import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.AbstractConfiguration;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationFactory;
import org.apache.logging.log4j.core.config.Reconfigurable;
import org.apache.logging.log4j.core.config.composite.CompositeConfiguration;
import org.apache.logging.log4j.core.config.xml.XmlConfigurationFactory;
import org.apache.logging.log4j.core.util.Source;
import org.apache.logging.log4j.core.util.Watcher;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusLogger;

public class Repro {

    static Path dir;
    static long clock = 1_700_000_000_000L;

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        dir = Files.createTempDirectory(new File(args[1]).toPath(), scenario + "-");
        switch (scenario) {
            case "S1":
                explicitFactory("second file deleted", false, true, false);
                break;
            case "S2":
                explicitFactory("first file deleted", true, false, false);
                break;
            case "S3":
                explicitFactory("both files deleted", true, true, false);
                break;
            case "S4":
                explicitFactory("second file is not XML any more", false, false, true);
                break;
            case "S5":
                defaultFactory("second file deleted", true, false);
                break;
            case "S6":
                defaultFactory("second file is not XML any more", false, true);
                break;
            case "S7":
                watcherAfterFailedReload();
                break;
            case "S8":
                explicitFactory("nothing lost, both files changed", false, false, false);
                break;
            default:
                throw new IllegalArgumentException(scenario);
        }
    }

    static void explicitFactory(final String what, final boolean dropFirst, final boolean dropSecond, final boolean breakSecond)
            throws Exception {
        final XmlConfigurationFactory factory = new XmlConfigurationFactory();
        ConfigurationFactory.setConfigurationFactory(factory);
        final Path first = write("first", Level.INFO, 0);
        final Path second = write("second", Level.INFO, 0);
        final LoggerContext ctx = new LoggerContext("explicit");
        final CompositeConfiguration composite = new CompositeConfiguration(Arrays.asList(
                (AbstractConfiguration) factory.getConfiguration(ctx, "first", first.toUri()),
                (AbstractConfiguration) factory.getConfiguration(ctx, "second", second.toUri())));
        ctx.start(composite);
        print("started, factory set with ConfigurationFactory.setConfigurationFactory(XmlConfigurationFactory)", ctx, composite);

        change(first, "first", dropFirst, false);
        change(second, "second", dropSecond, breakSecond);
        reload("reload, " + what, ctx, composite);

        write("first", Level.WARN, 0);
        write("second", Level.TRACE, 0);
        reload("reload, both files back (first=WARN second=TRACE)", ctx, composite);
        ctx.stop();
    }

    static void defaultFactory(final String what, final boolean dropSecond, final boolean breakSecond) throws Exception {
        final Path first = write("first", Level.INFO, 0);
        final Path second = write("second", Level.INFO, 0);
        System.setProperty("log4j2.configurationFile", first + "," + second);
        final LoggerContext ctx = new LoggerContext("default");
        ctx.start();
        final Configuration started = ctx.getConfiguration();
        print("started, default factory, log4j2.configurationFile=first.xml,second.xml", ctx, started);

        write("first", Level.DEBUG, 0);
        change(second, "second", dropSecond, breakSecond);
        reload("reload, first=DEBUG, " + what, ctx, started);

        write("first", Level.WARN, 0);
        write("second", Level.TRACE, 0);
        reload("reload, both files back (first=WARN second=TRACE)", ctx, started);
        ctx.stop();
    }

    static void watcherAfterFailedReload() throws Exception {
        final XmlConfigurationFactory factory = new XmlConfigurationFactory();
        ConfigurationFactory.setConfigurationFactory(factory);
        final Path first = write("first", Level.INFO, 1);
        final Path second = write("second", Level.INFO, 1);
        final LoggerContext ctx = new LoggerContext("watcher");
        final CompositeConfiguration composite = new CompositeConfiguration(Arrays.asList(
                (AbstractConfiguration) factory.getConfiguration(ctx, "first", first.toUri()),
                (AbstractConfiguration) factory.getConfiguration(ctx, "second", second.toUri())));
        ctx.start(composite);
        print("started, monitorInterval=1 in both files", ctx, composite);
        System.out.println("  watchers modified? " + watchers(ctx.getConfiguration()));

        Files.delete(second);
        System.out.println("  second.xml deleted; watchers modified? " + watchers(ctx.getConfiguration()));
        reload("reload as the watcher would call it, second file deleted", ctx, composite);
        System.out.println("  after the failed reload; watchers modified? " + watchers(ctx.getConfiguration()));

        write("second", Level.TRACE, 1);
        System.out.println("  second.xml written again; watchers modified? " + watchers(ctx.getConfiguration()));
        reload("reload as the watcher would call it, second file back (second=TRACE)", ctx, composite);
        System.out.println("  after the good reload; watchers modified? " + watchers(ctx.getConfiguration()));
        ctx.stop();
    }

    static String watchers(final Configuration configuration) {
        final List<String> out = new ArrayList<>();
        for (final Map.Entry<Source, Watcher> entry :
                configuration.getWatchManager().getConfigurationWatchers().entrySet()) {
            final File file = entry.getKey().getFile();
            out.add((file == null ? String.valueOf(entry.getKey()) : file.getName()) + "="
                    + entry.getValue().isModified());
        }
        return new TreeSet<>(out).toString();
    }

    static void change(final Path file, final String name, final boolean drop, final boolean broken) throws Exception {
        if (drop) {
            Files.delete(file);
        } else if (broken) {
            Files.write(file, "this is not XML".getBytes(StandardCharsets.UTF_8));
            file.toFile().setLastModified(clock += 5000);
        } else {
            write(name, Level.DEBUG, 0);
        }
    }

    static void reload(final String label, final LoggerContext ctx, final Configuration started) {
        final Configuration before = ctx.getConfiguration();
        final int statusBefore = StatusLogger.getLogger().getStatusData().size();
        String thrown = "nothing";
        try {
            ctx.onChange((Reconfigurable) before);
        } catch (final Throwable t) {
            final StackTraceElement at = t.getStackTrace().length > 0 ? t.getStackTrace()[0] : null;
            thrown = t.getClass().getName() + (at == null ? "" : " at " + at.getClassName() + "." + at.getMethodName());
        }
        final Configuration after = ctx.getConfiguration();
        System.out.println("  " + label);
        System.out.println("    thrown: " + thrown + " | active configuration replaced: " + (after != before));
        System.out.println("    " + describe(ctx));
        final List<StatusData> status = StatusLogger.getLogger().getStatusData();
        for (final StatusData data : status.subList(Math.min(statusBefore, status.size()), status.size())) {
            if (data.getLevel().isMoreSpecificThan(Level.WARN)) {
                final String text = data.getMessage().getFormattedMessage();
                System.out.println("    status " + data.getLevel() + ": " + (text.length() > 150 ? text.substring(0, 150) : text));
            }
        }
    }

    static void print(final String label, final LoggerContext ctx, final Configuration started) {
        System.out.println("  " + label);
        System.out.println("    " + describe(ctx));
    }

    static String describe(final LoggerContext ctx) {
        final Configuration c = ctx.getConfiguration();
        return "config=" + c.getClass().getSimpleName() + " children=" + children(c) + " loggers="
                + new TreeSet<>(c.getLoggers().keySet()) + " first=" + level(c, "first") + " second="
                + level(c, "second");
    }

    static String level(final Configuration c, final String name) {
        return c.getLoggers().containsKey(name) ? String.valueOf(c.getLoggers().get(name).getLevel()) : "absent";
    }

    @SuppressWarnings("unchecked")
    static String children(final Configuration c) {
        if (!(c instanceof CompositeConfiguration)) {
            return "[]";
        }
        try {
            final java.lang.reflect.Field field = CompositeConfiguration.class.getDeclaredField("configurations");
            field.setAccessible(true);
            final List<String> names = new ArrayList<>();
            for (final AbstractConfiguration child : (List<AbstractConfiguration>) field.get(c)) {
                final URI uri = child.getConfigurationSource().getURI();
                names.add(child.getClass().getSimpleName() + "("
                        + (uri == null ? "no URI" : new File(uri.getPath()).getName()) + ")");
            }
            return names.toString();
        } catch (final ReflectiveOperationException e) {
            return "[?]";
        }
    }

    static Path write(final String name, final Level level, final int monitorInterval) throws Exception {
        final Path path = dir.resolve(name + ".xml");
        final String monitor = monitorInterval > 0 ? " monitorInterval=\"" + monitorInterval + "\"" : "";
        final String xml = "<Configuration name=\"" + name + "\" status=\"WARN\"" + monitor + "><Loggers><Logger name=\""
                + name + "\" level=\"" + level + "\"/><Root level=\"ERROR\"/></Loggers></Configuration>";
        Files.write(path, xml.getBytes(StandardCharsets.UTF_8));
        path.toFile().setLastModified(clock += 5000);
        return path;
    }
}
