package repro;

import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.plugins.util.PluginManager;
import org.apache.logging.log4j.core.config.plugins.util.PluginType;
import org.apache.logging.log4j.core.lookup.Interpolator;
import org.apache.logging.log4j.core.lookup.StrLookup;
import org.apache.logging.log4j.util.PropertiesUtil;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
public class App {

    private static final Logger LOG = LogManager.getLogger(App.class);

    public static void main(final String[] args) {
        System.out.println("RESULT boot=" + SpringBootVersion.getVersion() + " log4j="
                + LoggerContext.class.getPackage().getImplementationVersion() + " java="
                + System.getProperty("java.version") + " log4j-spring-boot on class path="
                + present("org.apache.logging.log4j.spring.boot.SpringLookup"));
        final ConfigurableApplicationContext ctx;
        try {
            ctx = SpringApplication.run(App.class, args);
        } catch (final Throwable ex) {
            Throwable cause = ex;
            int depth = 0;
            while (cause != null && depth < 6) {
                System.out.println("RESULT startup=FAILED cause[" + depth + "] " + cause.getClass().getName() + ": "
                        + cause.getMessage());
                if (cause.getCause() == null) {
                    final StackTraceElement[] frames = cause.getStackTrace();
                    for (int i = 0; i < Math.min(4, frames.length); i++) {
                        System.out.println("RESULT   thrown at " + frames[i]);
                    }
                }
                cause = cause.getCause();
                depth++;
            }
            System.exit(1);
            return;
        }
        System.out.println("RESULT startup=OK loggingSystem="
                + ctx.getBean(LoggingSystem.class).getClass().getName());
        LOG.info("probe");
        LogManager.getLogger("extra").info("composite-probe");
        final LoggerContext lc = (LoggerContext) LogManager.getContext(false);
        final Configuration configuration = lc.getConfiguration();
        System.out.println("RESULT configuration=" + configuration.getClass().getSimpleName() + " appenders="
                + new java.util.TreeSet<String>(configuration.getAppenders().keySet()));
        final StrLookup resolver = configuration.getStrSubstitutor().getVariableResolver();
        if (resolver instanceof Interpolator) {
            final Map<String, StrLookup> map = ((Interpolator) resolver).getStrLookupMap();
            final StrLookup spring = map.get("spring");
            System.out.println("RESULT lookup spring -> " + (spring == null ? "none" : spring.getClass().getName()));
        }
        System.out.println("RESULT ${spring:spring.application.name} resolves to -> "
                + configuration.getStrSubstitutor().replace("${spring:spring.application.name}"));
        final PluginManager pm = new PluginManager("Core");
        pm.collectPlugins();
        final PluginType<?> arbiter = pm.getPluginType("springprofile");
        System.out.println("RESULT arbiter SpringProfile -> "
                + (arbiter == null ? "none" : arbiter.getPluginClass().getName()));
        System.out.println("RESULT property log4j2.reproProbe from application.properties -> "
                + PropertiesUtil.getProperties().getStringProperty("log4j2.reproProbe"));
        ctx.close();
        System.exit(0);
    }

    private static boolean present(final String name) {
        try {
            Class.forName(name);
            return true;
        } catch (final ClassNotFoundException ex) {
            return false;
        }
    }
}
