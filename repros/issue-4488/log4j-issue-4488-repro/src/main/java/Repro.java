import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;

public class Repro {

    private static final Pattern STATUS = Pattern.compile("^(?:\\S+ \\S+ )?(ERROR|WARN) (.*)$");

    private static final Pattern UNUSED_ATTRIBUTE =
            Pattern.compile("(\\w+) contains (?:an invalid element or attribute|invalid attributes) (.*)$");

    private static final Pattern UNUSED_CHILD =
            Pattern.compile("(\\w+) has no (?:field or )?parameter that matches element (\\w+)");

    private static final int CAPTURE_LIMIT = 1_000_000;

    public static void main(final String[] args) throws Exception {
        final String mode = System.getProperty("mode", "reporter");
        final PrintStream originalErr = System.err;
        final PrintStream originalOut = System.out;
        final ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setErr(new PrintStream(new Tee(originalErr, captured), true, StandardCharsets.UTF_8));
        System.setOut(new PrintStream(new Tee(originalOut, captured), true, StandardCharsets.UTF_8));
        LogManager.getLogger(Repro.class).info("hello");
        LogManager.shutdown();
        System.setErr(originalErr);
        System.setOut(originalOut);

        final List<String> statusLines = new ArrayList<>();
        final List<String> reported = new ArrayList<>();
        for (final String line : captured.toString(StandardCharsets.UTF_8).split("\\R")) {
            final Matcher status = STATUS.matcher(line);
            if (!status.find()) {
                continue;
            }
            final String text = status.group(1) + " " + status.group(2);
            statusLines.add(text);
            final Matcher attribute = UNUSED_ATTRIBUTE.matcher(text);
            if (attribute.find()) {
                for (final String name : attribute.group(2).replace("\"", "").split(", ")) {
                    reported.add(attribute.group(1) + ":" + name.trim());
                }
            }
            final Matcher child = UNUSED_CHILD.matcher(text);
            if (child.find()) {
                reported.add(child.group(1) + ":<" + child.group(2) + ">");
            }
        }

        System.out.println("mode: " + mode);
        System.out.println("status-lines: " + statusLines.size());
        for (final String line : statusLines) {
            System.out.println("status: " + line);
        }
        System.out.println("reported-as-invalid: " + reported);

        boolean pass = true;
        final Path markerFile = Paths.get(System.getProperty("marker.file"));
        final String markerText = System.getProperty("marker.text");
        final boolean loaded = Files.isRegularFile(markerFile)
                && new String(Files.readAllBytes(markerFile), StandardCharsets.UTF_8).contains(markerText);
        pass &= verdict(
                loaded,
                "config-loaded",
                (markerText.isEmpty() ? "created by the configuration: " : "'" + markerText + "' in ") + markerFile.getFileName());

        for (final String token : list("must.report")) {
            final String needle = token.toLowerCase(Locale.ROOT);
            final boolean found =
                    statusLines.stream().anyMatch(line -> line.toLowerCase(Locale.ROOT).contains(needle));
            pass &= verdict(found, "validation-error-reported", "a status line names '" + token + "'");
        }

        final List<String> trulyInvalid = list("truly.invalid");
        for (final String item : trulyInvalid) {
            pass &= verdict(reported.contains(item), "control-truly-invalid-reported", item);
        }

        final List<String> falselyReported = new ArrayList<>(reported);
        falselyReported.removeAll(trulyInvalid);
        pass &= verdict(
                falselyReported.isEmpty(), "no-valid-attribute-or-element-reported", "falsely reported " + falselyReported);

        System.out.println("RESULT " + mode + " " + (pass ? "PASS" : "FAIL"));
    }

    private static boolean verdict(final boolean ok, final String name, final String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + ": " + detail);
        return ok;
    }

    private static List<String> list(final String property) {
        final List<String> values = new ArrayList<>();
        for (final String value : System.getProperty(property, "").split(",")) {
            if (!value.trim().isEmpty()) {
                values.add(value.trim());
            }
        }
        return values;
    }

    private static final class Tee extends OutputStream {
        private final OutputStream target;
        private final ByteArrayOutputStream copy;

        Tee(final OutputStream target, final ByteArrayOutputStream copy) {
            this.target = target;
            this.copy = copy;
        }

        @Override
        public void write(final int b) throws IOException {
            target.write(b);
            if (copy.size() < CAPTURE_LIMIT) {
                copy.write(b);
            }
        }

        @Override
        public void write(final byte[] buffer, final int offset, final int length) throws IOException {
            target.write(buffer, offset, length);
            if (copy.size() < CAPTURE_LIMIT) {
                copy.write(buffer, offset, length);
            }
        }
    }
}
