import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.FileTime;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Repro {

    private static final long PERIOD = 1000L;
    private static final int LINE = 100;
    private static int written;

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        final File dir = new File(args[1]);
        final int periods = Integer.parseInt(args[2]);
        final boolean direct = scenario.startsWith("W");
        final boolean continuous = scenario.equals("R") || direct;
        final String size = scenario.equals("R") ? "1500" : "700";
        Files.createDirectories(dir.toPath());
        final String config = new File(Repro.class.getResource(direct ? "/direct.xml" : scenario.equals("O1") ? "/onstartup1.xml" : scenario.equals("O2") ? "/onstartup2.xml" : "/default.xml").toURI()).getAbsolutePath();
        System.setProperty("logdir", dir.getAbsolutePath());
        System.setProperty("size", size);
        System.setProperty("max", scenario.equals("D3") ? "3" : "40");
        System.setProperty("ext", scenario.equals("WZ") ? ".gz" : "");
        System.setProperty("eos", Boolean.toString(scenario.equals("E")));
        System.setProperty("log4j.configurationFile", config);
        System.setProperty("log4j2.configurationFile", config);
        System.setProperty("log4j.configuration.location", config);

        final long deadline = System.currentTimeMillis() + 3 * PERIOD;
        long phase = System.currentTimeMillis() % PERIOD;
        while (phase < 20 || phase >= 100) {
            if (System.currentTimeMillis() > deadline) {
                System.out.println("ERROR start not aligned, phase=" + phase);
                System.exit(2);
            }
            Thread.sleep(2);
            phase = System.currentTimeMillis() % PERIOD;
        }
        final long first = System.currentTimeMillis() / PERIOD * PERIOD;
        if (scenario.equals("E") || scenario.startsWith("O")) {
            final long old = first - 5 * PERIOD + 300;
            final Path file = dir.toPath().resolve("app.log");
            final StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                final StringBuilder one = new StringBuilder(LINE);
                one.append(old).append(" seq=").append(written++).append(" OLD-FILE ");
                while (one.length() < LINE - 1) {
                    one.append('.');
                }
                sb.append(one).append('\n');
            }
            Files.write(file, sb.toString().getBytes(StandardCharsets.UTF_8));
            final FileTime t = FileTime.fromMillis(old);
            Files.getFileAttributeView(file, BasicFileAttributeView.class).setTimes(t, t, t);
            System.out.println(scenario + " old app.log: 3 lines, creation and modification time " + fmt(old) + " (5 periods before the start)");
        }
        final Logger logger = LogManager.getLogger("repro");
        System.out.println(scenario + " start=" + fmt(System.currentTimeMillis()) + " size=" + size + "B max="
                + System.getProperty("max") + " periods=" + periods + " shape=" + (continuous ? "one line every 25 ms" : "per period: 8 lines at +350 ms, 8 at +550 ms, 1 at +750 ms, 1 at +900 ms"));
        if (continuous) {
            final long end = first + periods * PERIOD + 500;
            while (System.currentTimeMillis() < end) {
                line(logger);
                Thread.sleep(25);
            }
        } else {
            for (int p = 0; p < periods; p++) {
                final long start = first + p * PERIOD;
                until(start + 350);
                for (int i = 0; i < 8; i++) {
                    line(logger);
                }
                until(start + 550);
                for (int i = 0; i < 8; i++) {
                    line(logger);
                }
                until(start + 750);
                line(logger);
                until(start + 900);
                line(logger);
            }
            until(first + periods * PERIOD + 500);
        }
        LogManager.shutdown();
        Thread.sleep(700);
        report(scenario, dir, Integer.parseInt(size));
    }

    private static void until(final long millis) throws InterruptedException {
        long left = millis - System.currentTimeMillis();
        while (left > 0) {
            Thread.sleep(Math.min(left, 5));
            left = millis - System.currentTimeMillis();
        }
    }

    private static void line(final Logger logger) {
        final StringBuilder sb = new StringBuilder(LINE);
        sb.append(System.currentTimeMillis()).append(" seq=").append(written++).append(' ');
        while (sb.length() < LINE - 1) {
            sb.append('.');
        }
        logger.info(sb.toString());
    }

    private static final class Row {
        String name;
        String stamp;
        String index;
        int lines;
        long bytes;
        long firstLine;
        long lastLine;
        long contentPeriod;
    }

    private static void report(final String scenario, final File dir, final int limit) throws Exception {
        final Pattern name = Pattern.compile("app-(\\d{8}-\\d{6})-(\\d+)\\.log(\\.gz)?");
        final SimpleDateFormat nameFormat = new SimpleDateFormat("yyyyMMdd-HHmmss");
        final Set<String> seen = new HashSet<>();
        final List<Row> rows = new ArrayList<>();
        final File[] files = dir.listFiles();
        for (final File f : files) {
            final List<String> content = new ArrayList<>();
            try (InputStream raw = Files.newInputStream(f.toPath());
                    InputStream in = f.getName().endsWith(".gz") ? new GZIPInputStream(raw) : raw;
                    BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    content.add(line);
                }
            }
            final Row row = new Row();
            row.name = f.getName();
            row.lines = content.size();
            row.bytes = (long) content.size() * LINE;
            final Matcher m = name.matcher(f.getName());
            if (m.matches()) {
                row.stamp = m.group(1);
                row.index = m.group(2);
            }
            final Map<Long, Integer> votes = new HashMap<>();
            for (final String line : content) {
                final String[] parts = line.split(" ");
                seen.add(parts[1]);
                final long t = Long.parseLong(parts[0]);
                if (row.firstLine == 0) {
                    row.firstLine = t;
                }
                row.lastLine = t;
                final long p = t / PERIOD * PERIOD;
                final Integer old = votes.get(p);
                votes.put(p, old == null ? 1 : old + 1);
            }
            int best = 0;
            for (final Map.Entry<Long, Integer> e : votes.entrySet()) {
                if (e.getValue() > best) {
                    best = e.getValue();
                    row.contentPeriod = e.getKey();
                }
            }
            rows.add(row);
        }
        Collections.sort(rows, new Comparator<Row>() {
            @Override
            public int compare(final Row a, final Row b) {
                return Long.compare(a.firstLine == 0 ? Long.MAX_VALUE : a.firstLine, b.firstLine == 0 ? Long.MAX_VALUE : b.firstLine);
            }
        });
        final Set<Long> deltas = new TreeSet<>();
        int archives = 0;
        int wrong = 0;
        long maxBytes = 0;
        System.out.println("  | # | made by | lines | bytes | first line | last line | expected name (period of the content) | actual name | actual - expected |");
        System.out.println("  |---|---|---|---|---|---|---|---|---|");
        int n = 0;
        for (final Row row : rows) {
            if (row.stamp == null) {
                System.out.println("  | - | active file | " + row.lines + " | " + row.bytes + " | " + (row.lines > 0 ? fmt(row.firstLine) : "-") + " | "
                        + (row.lines > 0 ? fmt(row.lastLine) : "-") + " | - | " + row.name + " | - |");
                continue;
            }
            if (row.lines == 0) {
                System.out.println("  | - | empty | 0 | 0 | - | - | - | " + row.name + " | - |");
                continue;
            }
            archives++;
            maxBytes = Math.max(maxBytes, row.bytes);
            final long named = nameFormat.parse(row.stamp).getTime();
            final long delta = (named - row.contentPeriod) / 1000;
            deltas.add(delta);
            if (delta != 0) {
                wrong++;
            }
            final String ext = row.name.substring(row.name.indexOf(".log"));
            System.out.println("  | " + ++n + " | " + (row.bytes > limit ? "size" : "cron or stop") + " | " + row.lines + " | " + row.bytes + " | " + fmt(row.firstLine) + " | " + fmt(row.lastLine)
                    + " | app-" + nameFormat.format(new Date(row.contentPeriod)) + "-<i>" + ext + " | " + row.name + " | " + delta + " s |");
        }
        System.out.println("SIG " + scenario + " nameMinusContentPeriod=" + deltas + " wrongNames=" + wrong + "/" + archives + " lost=" + (written - seen.size())
                + " maxFileBytes=" + maxBytes + " limit=" + limit + " | written=" + written + " found=" + seen.size());
    }

    private static String fmt(final long millis) {
        return new SimpleDateFormat("HH:mm:ss.SSS").format(new Date(millis));
    }
}
