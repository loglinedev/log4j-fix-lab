import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Repro {

    private static final long PERIOD = 2000L;
    private static final int OLD_LINES = 3;
    private static final String PAD = "................................................................";

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        final File dir = new File(args[1]);
        final int lines = Integer.parseInt(args[2]);
        final boolean startup = scenario.equals("S2") || scenario.equals("S4");
        final boolean size = scenario.equals("S3") || scenario.equals("S4");
        Files.createDirectories(dir.toPath());
        System.setProperty("logdir", dir.getAbsolutePath());
        System.setProperty("eos", Boolean.toString(startup));
        System.setProperty("log4j.configurationFile", size ? "cron-size.xml" : "cron.xml");

        final long deadline = System.currentTimeMillis() + 2 * PERIOD;
        long phase = System.currentTimeMillis() % PERIOD;
        while (phase < 250 || phase >= 350) {
            if (System.currentTimeMillis() > deadline) {
                System.out.println("ERROR start not aligned, phase=" + phase);
                System.exit(2);
            }
            Thread.sleep(5);
            phase = System.currentTimeMillis() % PERIOD;
        }
        int written = 0;
        if (startup) {
            final long old = System.currentTimeMillis() / PERIOD * PERIOD - 5 * PERIOD + 300;
            final Path file = dir.toPath().resolve("app.log");
            final StringBuilder sb = new StringBuilder();
            for (int i = 0; i < OLD_LINES; i++) {
                sb.append(old).append(" OLD seq=").append(written++).append(' ').append(PAD).append('\n');
            }
            Files.write(file, sb.toString().getBytes(StandardCharsets.UTF_8));
            final FileTime t = FileTime.fromMillis(old);
            Files.getFileAttributeView(file, BasicFileAttributeView.class).setTimes(t, t, t);
            final BasicFileAttributes a = Files.readAttributes(file, BasicFileAttributes.class);
            System.out.println(scenario + " old file: creation=" + fmt(a.creationTime().toMillis()) + " modified="
                    + fmt(a.lastModifiedTime().toMillis()) + " wanted=" + fmt(old));
        }
        final long start = System.currentTimeMillis();
        final Logger logger = LogManager.getLogger("repro");
        for (int i = 0; i < lines; i++) {
            logger.info("{} NEW seq={} {}", System.currentTimeMillis(), written++, PAD);
            Thread.sleep(100);
        }
        LogManager.shutdown();
        Thread.sleep(300);
        report(scenario, dir, written, start);
    }

    private static void report(final String scenario, final File dir, final int written, final long start)
            throws Exception {
        final Pattern name = Pattern.compile("app-(\\d{4}-\\d{2}-\\d{2}-\\d{2}-\\d{2}-\\d{2})(?:-(\\d+))?\\.log");
        final SimpleDateFormat nameFormat = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss");
        final File[] files = dir.listFiles();
        Arrays.sort(files);
        final Set<String> seen = new HashSet<>();
        final Set<Long> deltas = new TreeSet<>();
        final List<String> rows = new ArrayList<>();
        String oldArchive = "none";
        int archives = 0;
        for (final File f : files) {
            final List<String> content = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            for (final String line : content) {
                final String[] parts = line.split(" ");
                seen.add(parts[2]);
            }
            final Matcher m = name.matcher(f.getName());
            if (!m.matches() || content.isEmpty()) {
                rows.add("  " + f.getName() + " lines=" + content.size() + (m.matches() ? " EMPTY ARCHIVE" : " (active file)"));
                continue;
            }
            archives++;
            final long first = Long.parseLong(content.get(0).split(" ")[0]);
            final long last = Long.parseLong(content.get(content.size() - 1).split(" ")[0]);
            final long named = nameFormat.parse(m.group(1)).getTime();
            final long delta = (named - first / PERIOD * PERIOD) / 1000;
            final boolean old = content.get(0).contains(" OLD ");
            if (old) {
                oldArchive = delta + "s";
            } else {
                deltas.add(delta);
            }
            rows.add("  +" + (named - start / PERIOD * PERIOD) / 1000 + "s" + (m.group(2) != null ? " i=" + m.group(2) : "")
                    + " lines=" + content.size() + " first=" + fmt(first) + " last=" + fmt(last)
                    + " nameMinusPeriodOfFirstLine=" + delta + "s" + (old ? " OLD-FILE" : ""));
        }
        for (final String row : rows) {
            System.out.println(row);
        }
        System.out.println("SIG " + scenario + " deltas=" + deltas + " oldFileArchive=" + oldArchive + " lost="
                + (written - seen.size()) + " | archives=" + archives + " written=" + written + " found=" + seen.size());
    }

    private static String fmt(final long millis) {
        return new SimpleDateFormat("HH:mm:ss.SSS").format(new Date(millis));
    }
}
