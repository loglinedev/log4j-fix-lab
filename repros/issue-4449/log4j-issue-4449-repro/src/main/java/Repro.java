import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Repro {
    static final long PERIOD = 60000;

    public static void main(final String[] args) throws Exception {
        if ("check".equals(args[0])) {
            check(new File(args[1]), Integer.parseInt(args[2]), Long.parseLong(args[3]));
            return;
        }
        final String run = args[0];
        final long startAfter = Long.parseLong(args[2]);
        final long windowLow = Long.parseLong(args[3]);
        final long windowHigh = Long.parseLong(args[4]);
        final long duration = Long.parseLong(args[5]);
        final long giveUp = System.currentTimeMillis() + Math.max(0, startAfter - System.currentTimeMillis()) + 3 * PERIOD;
        while (true) {
            final long now = System.currentTimeMillis();
            if (now >= startAfter && now % PERIOD >= windowLow && now % PERIOD < windowHigh) {
                break;
            }
            if (now > giveUp) {
                System.out.println("ERROR start window missed");
                System.exit(3);
            }
            Thread.sleep(5);
        }
        final long start = System.currentTimeMillis();
        System.out.println("run=" + run + " start=" + start + " period=" + (start - start % PERIOD) + " offsetInPeriod="
                + start % PERIOD);
        System.setProperty("logdir", args[1]);
        System.setProperty("log4j2.configurationFile", "cron.properties");
        final Logger logger = LogManager.getLogger(Repro.class);
        int seq = 0;
        while (System.currentTimeMillis() - start < duration) {
            logger.info("run={} seq={} t={}", run, seq++, System.currentTimeMillis());
            Thread.sleep(100);
        }
        LogManager.shutdown();
        System.out.println("run=" + run + " logged=" + seq + " end=" + System.currentTimeMillis());
    }

    private static void check(final File dir, final int written, final long periodOfRunA) throws Exception {
        final SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd-HH-mm");
        final File[] files = dir.listFiles();
        Arrays.sort(files);
        final Set<String> found = new TreeSet<>();
        final List<String> holdersOfA = new ArrayList<>();
        for (final File file : files) {
            final List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            found.addAll(lines);
            long a = 0;
            long b = 0;
            for (final String line : lines) {
                if (line.startsWith("run=A")) {
                    a++;
                } else if (line.startsWith("run=B")) {
                    b++;
                }
            }
            String offset = "";
            if (!file.getName().equals("logFile.log")) {
                final long name = format.parse(file.getName().substring("logFile.log.".length())).getTime();
                final String first = lines.isEmpty() ? null : lines.get(0);
                if (first != null) {
                    final long t = Long.parseLong(first.substring(first.indexOf(" t=") + 3));
                    offset = " name-minus-period-of-first-line=" + (name - (t - t % PERIOD)) / 1000 + "s";
                }
                if (a > 0) {
                    holdersOfA.add(file.getName() + " (name minus period of run A's file = " + (name - periodOfRunA) / 1000 + "s)");
                }
            } else if (a > 0) {
                holdersOfA.add("logFile.log (never archived)");
            }
            System.out.println("FILE " + file.getName() + " linesA=" + a + " linesB=" + b + offset);
        }
        System.out.println("SIG written=" + written + " found=" + found.size() + " lost=" + (written - found.size())
                + " | run A's lines are in: " + (holdersOfA.isEmpty() ? "no file" : holdersOfA));
    }
}
