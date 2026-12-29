import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configurator;

public class RetentionRepro {

    private static final String PAD = new String(new char[80]).replace('\0', 'x');

    public static void main(final String[] args) throws Exception {
        final String rule = args[0];
        final int events = Integer.parseInt(args[1]);
        final Path dir = Files.createTempDirectory("issue4580-retention");
        final Path config = dir.resolve("log4j2.xml");
        Files.write(config, config(dir.resolve("logs"), rule).getBytes(StandardCharsets.UTF_8));
        final LoggerContext context = Configurator.initialize("retention", null, config.toUri());
        final Logger logger = LogManager.getLogger("retention");
        for (int i = 0; i < events; i++) {
            logger.info("seq={} {}", i, PAD);
        }
        Configurator.shutdown(context);
        report(rule, events, dir.resolve("logs"));
    }

    private static String config(final Path logs, final String rule) {
        final String conditions;
        switch (rule) {
            case "name-only":
                conditions = "<IfFileName glob=\"app-*.log\"/>";
                break;
            case "age":
                conditions = "<IfFileName glob=\"app-*.log\"><IfLastModified age=\"PT1M\"/></IfFileName>";
                break;
            case "count":
                conditions = "<IfFileName glob=\"app-*.log\"><IfAccumulatedFileCount exceeds=\"3\"/></IfFileName>";
                break;
            default:
                throw new IllegalArgumentException(rule);
        }
        return "<Configuration status=\"WARN\"><Appenders>"
                + "<RollingFile name=\"R\" filePattern=\"" + logs + "/app-%i.log\">"
                + "<PatternLayout pattern=\"%m%n\"/>"
                + "<Policies><SizeBasedTriggeringPolicy size=\"2 KB\"/></Policies>"
                + "<DirectWriteRolloverStrategy maxFiles=\"100000\">"
                + "<Delete basePath=\"" + logs + "\" maxDepth=\"1\">" + conditions + "</Delete>"
                + "</DirectWriteRolloverStrategy></RollingFile></Appenders>"
                + "<Loggers><Root level=\"info\"><AppenderRef ref=\"R\"/></Root></Loggers></Configuration>";
    }

    private static void report(final String rule, final int events, final Path logs) throws IOException {
        final TreeSet<Integer> seen = new TreeSet<>();
        final List<String> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(logs, "app-*.log")) {
            for (final Path file : stream) {
                files.add(file.getFileName().toString());
                for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.startsWith("seq=")) {
                        seen.add(Integer.parseInt(line.substring(4, line.indexOf(' '))));
                    }
                }
            }
        }
        Collections.sort(files);
        int gaps = 0;
        if (!seen.isEmpty()) {
            gaps = seen.last() - seen.first() + 1 - seen.size();
        }
        final boolean lastPresent = !seen.isEmpty() && seen.last() == events - 1;
        System.out.println("rule=" + rule + " events=" + events + " files left=" + files.size() + " events left="
                + seen.size() + " first=" + (seen.isEmpty() ? "none" : seen.first()) + " last="
                + (seen.isEmpty() ? "none" : seen.last()) + " missing inside first..last=" + gaps
                + " last event present=" + lastPresent + " files=" + files);
        System.out.println(gaps == 0 && lastPresent
                ? "PASS the events left are one unbroken run that ends at the last event"
                : "FAIL events written after the oldest surviving event are missing");
    }
}
