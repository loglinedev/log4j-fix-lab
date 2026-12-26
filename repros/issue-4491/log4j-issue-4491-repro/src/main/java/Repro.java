import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configuration;

public class Repro {

    public static void main(final String[] args) throws Exception {
        Files.write(Paths.get("seed.log"), "seed\n".getBytes(StandardCharsets.UTF_8));
        Files.deleteIfExists(Paths.get("app.log"));
        final Configuration c = ((LoggerContext) LogManager.getContext(false)).getConfiguration();
        final String config = c.getClass().getSimpleName() + ":" + c.getConfigurationSource().getLocation();
        if ("reporter".equals(args[0])) {
            LogManager.getLogger("org.example.Service").debug("m");
            LogManager.getLogger("app").info("appended");
            LogManager.shutdown();
            System.out.println("RESULT\treporter: configuration loaded\t" + config);
            System.out.println("RESULT\treporter: app.log (additivity: yes, expected 2 lines)\t" + read("app.log"));
            System.out.println("RESULT\treporter: seed.log (append: yes, expected [seed, appended])\t" + read("seed.log"));
        } else {
            LogManager.getLogger("app").info("appended");
            LogManager.shutdown();
            System.out.println("RESULT\tminimal: configuration loaded\t" + config);
            System.out.println("RESULT\tminimal: seed.log (append: yes, expected [seed, appended])\t" + read("seed.log"));
        }
    }

    static List<String> read(final String name) throws Exception {
        return new File(name).exists()
                ? Files.readAllLines(Paths.get(name), StandardCharsets.UTF_8)
                : Collections.<String>emptyList();
    }
}
