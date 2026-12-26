import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configurator;

public class DirectWriteScenario {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    public static void main(final String[] args) throws Exception {
        final Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(50_000);
            } catch (final InterruptedException e) {
                return;
            }
            System.out.println("FAIL watchdog: still running after 50 s");
            Runtime.getRuntime().halt(3);
        });
        watchdog.setDaemon(true);
        watchdog.start();

        final File base = new File(args[0]);
        final LocalDate today = LocalDate.now();
        System.out.println("started " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS zzz").format(new Date())
                + " (" + today.getDayOfWeek() + ")");

        oneLine(base, "yearly", "yearly.log-" + today.withDayOfYear(1).format(DAY),
                "yearly.log-" + today.format(DAY));
        oneLine(base, "weekly", "error.log-"
                + today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).format(DAY),
                "error.log-" + today.format(DAY));
        oneLine(base, "size-only", "size.log-" + today.format(DAY) + "-1", null);
        waitUntilMinuteHasRoom();
        oneLine(base, "time-based", "time.log-" + new SimpleDateFormat("yyyyMMdd-HHmm").format(new Date()), null);
        tick(base);
        System.exit(0);
    }

    private static LoggerContext start(final File dir, final String name) throws Exception {
        Files.createDirectories(dir.toPath());
        System.setProperty("repro.dir", dir.getPath());
        return Configurator.initialize(
                "pr4227-" + name, null, DirectWriteScenario.class.getResource("/" + name + ".xml").toURI());
    }

    private static void oneLine(final File base, final String name, final String expected, final String startName)
            throws Exception {
        final File dir = new File(base, name);
        final LoggerContext context = start(dir, name);
        context.getLogger("repro").info("one line");
        Configurator.shutdown(context);
        final String[] files = dir.list();
        Arrays.sort(files);
        final boolean ok = files.length == 1 && files[0].equals(expected);
        System.out.println((ok ? "PASS " : "FAIL ") + name + ": expected [" + expected + "], observed "
                + Arrays.toString(files)
                + (startName != null && files.length == 1 && files[0].equals(startName) && !ok
                        ? " (the day the appender started)" : ""));
    }

    private static void waitUntilMinuteHasRoom() throws InterruptedException {
        while (System.currentTimeMillis() % 60_000 > 55_000) {
            Thread.sleep(100);
        }
    }

    private static void tick(final File base) throws Exception {
        final File dir = new File(base, "tick");
        final SimpleDateFormat stamp = new SimpleDateFormat("HH:mm:ss.SSS");
        final SimpleDateFormat nameFormat = new SimpleDateFormat("HHmmss");
        while (System.currentTimeMillis() % 2000 < 1250 || System.currentTimeMillis() % 2000 > 1350) {
            Thread.sleep(5);
        }
        final long started = System.currentTimeMillis();
        final LoggerContext context = start(dir, "tick");
        int written = 0;
        while (System.currentTimeMillis() < started + 6500) {
            final long now = System.currentTimeMillis();
            final long phase = now % 2000;
            if (phase >= 250 && phase <= 1800) {
                context.getLogger("repro").info(now + " " + stamp.format(new Date(now)));
                written++;
            }
            Thread.sleep(150);
        }
        Configurator.shutdown(context);
        System.out.println("tick: appender started at " + stamp.format(new Date(started)) + ", period started at "
                + stamp.format(new Date(started / 2000 * 2000)) + ", " + written + " lines written");
        final String[] files = dir.list();
        Arrays.sort(files);
        int found = 0;
        for (final String file : files) {
            final List<String> lines = Files.readAllLines(new File(dir, file).toPath(), UTF_8);
            found += lines.size();
            if (lines.isEmpty()) {
                System.out.println("FAIL tick " + file + ": empty");
                continue;
            }
            final long first = Long.parseLong(lines.get(0).split(" ")[0]);
            final long last = Long.parseLong(lines.get(lines.size() - 1).split(" ")[0]);
            final String expected = "tick.log-" + nameFormat.format(new Date(first / 2000 * 2000));
            final boolean onePeriod = first / 2000 == last / 2000;
            System.out.println((file.equals(expected) && onePeriod ? "PASS " : "FAIL ") + "tick " + file + ": "
                    + lines.size() + " lines from " + lines.get(0).split(" ")[1] + " to "
                    + lines.get(lines.size() - 1).split(" ")[1] + ", period name " + expected
                    + (onePeriod ? "" : ", lines of more than one period"));
        }
        System.out.println((found == written ? "PASS " : "FAIL ") + "tick: " + found + " of " + written
                + " lines found in " + files.length + " files");
    }
}
