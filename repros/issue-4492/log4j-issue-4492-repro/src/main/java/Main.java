import java.io.File;
import java.io.FileInputStream;
import java.util.Arrays;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Reconfigurable;
import org.apache.logging.log4j.core.config.composite.CompositeConfiguration;

public class Main {
    public static void main(String[] args) throws Exception {
        File base = new File("base.xml");
        File overlay = new File("overlay.xml");
        Configuration composite = new CompositeConfiguration(Arrays.asList(
                new CustomXmlConfiguration(null, new ConfigurationSource(new FileInputStream(base), base)),
                new CustomXmlConfiguration(null, new ConfigurationSource(new FileInputStream(overlay), overlay))));
        LoggerContext ctx = Configurator.initialize(Main.class.getClassLoader(), composite);
        System.out.println(ctx.getLogger("from.setup").isTraceEnabled());
        ctx.onChange((Reconfigurable) ctx.getConfiguration());
        System.out.println(ctx.getLogger("from.setup").isTraceEnabled());
        Configurator.shutdown(ctx);
    }
}
