import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import org.slf4j.Logger;

public class Writer {

    private static final Path LOG_DIRECTORY = Paths.get("log");
    private static final String THIS_TEXT_MAKES_GZ_LONGER = "0000".repeat(4096);

    public static void main(String[] args) {
        final long seconds = Long.parseLong(args[0]);
        final boolean countInProcess = args.length > 1 && "inproc".equals(args[1]);
        final long deadline = System.currentTimeMillis() + seconds * 1000;
        final Logger log = org.slf4j.LoggerFactory.getLogger(Writer.class);
        long written = 0;
        while (deadline > System.currentTimeMillis()) {
            log.info("{}  -  {}", ++written, THIS_TEXT_MAKES_GZ_LONGER);
        }
        System.out.println("written=" + written);
        if (countInProcess) {
            System.out.println("inproc=" + countAsTheReporterTestDoes());
        }
    }

    private static String countAsTheReporterTestDoes() {
        long found = 0;
        try (Stream<Path> files = Files.walk(LOG_DIRECTORY)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                if (Files.isRegularFile(file)) {
                    String fileName = file.toString();
                    if (fileName.endsWith(".log")) {
                        try (BufferedReader reader = Files.newBufferedReader(file)) {
                            found += reader.lines().count();
                        }
                    } else if (fileName.endsWith(".gz")) {
                        try (BufferedReader reader = new BufferedReader(
                                new InputStreamReader(new GZIPInputStream(Files.newInputStream(file))))) {
                            found += reader.lines().count();
                        }
                    }
                }
            }
        } catch (Exception | Error e) {
            return "failed after " + found + ": " + e;
        }
        return Long.toString(found);
    }
}
