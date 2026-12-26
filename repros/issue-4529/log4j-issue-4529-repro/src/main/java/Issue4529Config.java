import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configurator;

public final class Issue4529Config {

    public static void main(final String[] args) throws Exception {
        final File base = new File(args[0]);
        final int trials = Integer.parseInt(args[1]);
        final int maxLeadMicros = Integer.parseInt(args[2]);
        final String label = args[3];
        final String config = new File(args[4]).toURI().toString();
        final Random random = new Random();
        final SimpleDateFormat stamp = new SimpleDateFormat("HH:mm:ss.SSS");
        final SimpleDateFormat name = new SimpleDateFormat("HHmmss");
        int lost = 0;
        int right = 0;
        int nextTick = 0;
        int other = 0;
        for (int i = 0; i < trials; i++) {
            final File dir = new File(base, "trial-" + i);
            Files.createDirectories(dir.toPath());
            Files.write(new File(dir, "app.log").toPath(), "A: in app.log before the start\n".getBytes(UTF_8));
            System.setProperty("repro.dir", dir.getPath());
            final int leadMicros = random.nextInt(maxLeadMicros + 1);
            long now = System.currentTimeMillis();
            long tick = (now / 1000 + 1) * 1000;
            if (tick - now < 60 + maxLeadMicros / 1000) {
                tick += 1000;
            }
            final long wake = tick - 5 - maxLeadMicros / 1000;
            while (System.currentTimeMillis() < wake) {
                Thread.sleep(1);
            }
            final long before = System.currentTimeMillis();
            long edge = System.currentTimeMillis();
            while (edge == before) {
                edge = System.currentTimeMillis();
            }
            final long target = System.nanoTime() + (tick - edge) * 1_000_000L - leadMicros * 1000L;
            while (System.nanoTime() < target) {
                Thread.yield();
            }
            final long n0 = System.nanoTime();
            final LoggerContext context = Configurator.initialize("issue4529-" + i, null, config);
            final long startMicros = (System.nanoTime() - n0) / 1000;
            context.getLogger("repro").info("B: logged right after the start");
            while (System.currentTimeMillis() < tick + 2150) {
                Thread.sleep(5);
            }
            context.getLogger("repro").info("C: logged after the second fire");
            Configurator.shutdown(context);

            final Map<String, String> files = new TreeMap<>();
            for (final File f : dir.listFiles()) {
                files.put(f.getName(), new String(Files.readAllBytes(f.toPath()), UTF_8).trim().replace('\n', '|'));
            }
            String holder = "none";
            for (final Map.Entry<String, String> e : files.entrySet()) {
                if (e.getValue().contains("A:")) {
                    holder = e.getKey();
                }
            }
            final String expected = "app-" + name.format(new Date(tick - 1000)) + ".log";
            final String ifLate = "app-" + name.format(new Date(tick)) + ".log";
            final String outcome;
            if (holder.equals("none")) {
                outcome = "LOST";
                lost++;
            } else if (holder.equals(expected)) {
                outcome = "ok";
                right++;
            } else if (holder.equals(ifLate)) {
                outcome = "started-after-the-tick";
                nextTick++;
            } else {
                outcome = "other";
                other++;
            }
            System.out.println("CTRIAL " + label + " " + i + " lead=" + leadMicros + "us start=" + startMicros + "us tick=" + stamp.format(new Date(tick))
                    + " expected=" + expected + " lineAin=" + holder + " " + outcome + (outcome.equals("ok") ? "" : " files=" + files));
            if (outcome.equals("ok") || outcome.equals("started-after-the-tick")) {
                for (final File f : dir.listFiles()) {
                    Files.deleteIfExists(f.toPath());
                }
                Files.deleteIfExists(dir.toPath());
            }
        }
        System.out.println("SIG CONFIG " + label + " config=" + new File(args[4]).getName() + " maxLead=" + maxLeadMicros + "us lineA-lost=" + lost + " of " + trials
                + " starts (first archive named right: " + right + ", start passed the tick, named right for the next one: " + nextTick + ", other: " + other + ")");
    }
}
