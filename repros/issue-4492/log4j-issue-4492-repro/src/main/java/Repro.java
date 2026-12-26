import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.AbstractConfiguration;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Reconfigurable;
import org.apache.logging.log4j.core.config.composite.CompositeConfiguration;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;
import org.apache.logging.log4j.core.util.Source;
import org.apache.logging.log4j.core.util.Watcher;

public class Repro {

    public static void main(String[] args) throws Exception {
        String scenario = args[0];
        File base = new File("base.xml");
        File overlay = new File("overlay.xml");
        Configuration configuration;
        if ("R3".equals(scenario)) {
            configuration = custom(base);
        } else if ("M1".equals(scenario)) {
            configuration = new CompositeConfiguration(Arrays.asList(
                    custom(base), new XmlConfiguration(null, new ConfigurationSource(new FileInputStream(overlay), overlay))));
        } else {
            configuration = new CompositeConfiguration(Arrays.asList(custom(base), custom(overlay)));
        }
        LoggerContext ctx = Configurator.initialize(Repro.class.getClassLoader(), configuration);
        report(scenario + " initial", ctx);
        if ("R2".equals(scenario)) {
            String text = new String(Files.readAllBytes(overlay.toPath()), StandardCharsets.UTF_8);
            Files.write(overlay.toPath(), text.replace("level=\"debug\"", "level=\"warn\"").getBytes(StandardCharsets.UTF_8));
            overlay.setLastModified(overlay.lastModified() + 5000);
            for (Map.Entry<Source, Watcher> entry :
                    ctx.getConfiguration().getWatchManager().getConfigurationWatchers().entrySet()) {
                System.out.println("  watcher " + entry.getKey().getFile().getName() + " modified=" + entry.getValue().isModified());
            }
            ctx.onChange((Reconfigurable) ctx.getConfiguration());
            report(scenario + " after overlay.xml was edited and the reload the watcher makes", ctx);
        } else {
            ctx.onChange((Reconfigurable) ctx.getConfiguration());
            report(scenario + " after onChange(config)", ctx);
        }
        Configurator.shutdown(ctx);
    }

    static AbstractConfiguration custom(File file) throws Exception {
        return new CustomXmlConfiguration(null, new ConfigurationSource(new FileInputStream(file), file));
    }

    static void report(String label, LoggerContext ctx) throws Exception {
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
        System.out.println((trace ? "PASS " : "FAIL ") + label + ": from.setup.trace=" + trace + " config="
                + active.getClass().getSimpleName() + " children=" + children + " loggers="
                + new ArrayList<>(active.getLoggers().keySet()) + " from.xml.level="
                + ctx.getLogger("from.xml").getLevel());
    }
}
