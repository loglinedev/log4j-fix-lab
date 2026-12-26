package org.apache.logging.log4j.core.appender.rolling;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.config.NullConfiguration;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

public final class Issue4529Race {

    private static final AtomicInteger SCHEDULER_ERRORS = new AtomicInteger();

    public static void main(final String[] args) throws Exception {
        final File base = new File(args[0]);
        final int trials = Integer.parseInt(args[1]);
        final int maxLeadMicros = Integer.parseInt(args[2]);
        final String label = args[3];
        final boolean statusDebug = Boolean.getBoolean("log4j2.debug");
        Files.createDirectories(base.toPath());
        StatusLogger.getLogger().registerListener(new StatusListener() {
            @Override
            public void log(final StatusData data) {
                if (statusDebug) {
                    System.err.println(data.getFormattedStatus());
                }
                if (data.getLevel().isMoreSpecificThan(Level.ERROR)
                        && String.valueOf(data.getMessage().getFormattedMessage()).contains("caught error running command")) {
                    SCHEDULER_ERRORS.incrementAndGet();
                }
            }

            @Override
            public Level getStatusLevel() {
                return statusDebug ? Level.TRACE : Level.ERROR;
            }

            @Override
            public void close() {}
        });
        final int load = Integer.getInteger("load", 0);
        for (int t = 0; t < load; t++) {
            final Thread spinner = new Thread(new Runnable() {
                @Override
                public void run() {
                    long x = 0;
                    while (true) {
                        x += System.nanoTime();
                    }
                }
            });
            spinner.setDaemon(true);
            spinner.start();
        }
        final Random random = new Random();
        final SimpleDateFormat stamp = new SimpleDateFormat("HH:mm:ss.SSS");
        int hit = 0;
        int ok = 0;
        int late = 0;
        int other = 0;
        int npe = 0;
        final int buckets = 10;
        final int[] hitBy = new int[buckets];
        final int[] firedBy = new int[buckets];
        final long[] initMicros = new long[trials];
        for (int i = 0; i < trials; i++) {
            final File dir = new File(base, "trial-" + i);
            Files.createDirectories(dir.toPath());
            final NullConfiguration configuration = new NullConfiguration();
            final CronTriggeringPolicy policy = CronTriggeringPolicy.createPolicy(configuration, "false", "* * * * * ?");
            final RollingFileManager manager = RollingFileManager.getFileManager(
                    new File(dir, "app.log").getPath(),
                    new File(dir, "app-%d{HHmmss}.log").getPath(),
                    true,
                    false,
                    policy,
                    DefaultRolloverStrategy.newBuilder().setMax("40").setConfig(configuration).build(),
                    null,
                    PatternLayout.createDefaultLayout(),
                    8192,
                    true,
                    false,
                    null,
                    null,
                    null,
                    configuration);
            final long[][] seen = new long[2][3];
            final CountDownLatch[] latches = {new CountDownLatch(1), new CountDownLatch(1)};
            final AtomicInteger count = new AtomicInteger();
            manager.addRolloverListener(new RolloverListener() {
                @Override
                public void rolloverTriggered(final String fileName) {
                    final int n = count.getAndIncrement();
                    if (n < 2) {
                        seen[n][0] = System.currentTimeMillis();
                        seen[n][1] = manager.getPatternProcessor().getPrevFileTime();
                        seen[n][2] = manager.getPatternProcessor().getCurrentFileTime();
                    }
                }

                @Override
                public void rolloverComplete(final String fileName) {
                    final int n = count.get();
                    if (n >= 1 && n <= 2) {
                        latches[n - 1].countDown();
                    }
                }
            });
            write(manager, "A: written before the first fire\n");
            final int errorsBefore = SCHEDULER_ERRORS.get();
            final int leadMicros = random.nextInt(maxLeadMicros + 1);

            long now = System.currentTimeMillis();
            long tick = (now / 1000 + 1) * 1000;
            if (tick - now < 60) {
                tick += 1000;
            }
            final long wake = tick - 30 - maxLeadMicros / 1000;
            while (System.currentTimeMillis() < wake) {
                Thread.sleep(1);
            }
            final long before = System.currentTimeMillis();
            long edge = System.currentTimeMillis();
            while (edge == before) {
                edge = System.currentTimeMillis();
            }
            final long edgeNanos = System.nanoTime();
            final long target = edgeNanos + (tick - edge) * 1_000_000L - leadMicros * 1000L;
            long spins = 0;
            while (System.nanoTime() < target) {
                spins++;
            }
            final long n0 = System.nanoTime();
            manager.initialize();
            final long n1 = System.nanoTime();
            initMicros[i] = (n1 - n0) / 1000;

            final boolean fired = latches[0].await(250, TimeUnit.MILLISECONDS);
            final int errors = SCHEDULER_ERRORS.get() - errorsBefore;
            String outcome;
            String detail = "";
            final int bucket = Math.min(buckets - 1, (int) ((long) leadMicros * buckets / (maxLeadMicros + 1)));
            if (errors > 0) {
                outcome = "SCHEDULER-ERROR";
                npe++;
            } else if (!fired) {
                outcome = "late";
                late++;
            } else {
                firedBy[bucket]++;
                if (seen[0][1] == tick) {
                    outcome = "HIT";
                    hit++;
                    hitBy[bucket]++;
                    write(manager, "B: written after the first fire\n");
                    latches[1].await(1500, TimeUnit.MILLISECONDS);
                    write(manager, "C: written after the second fire\n");
                } else if (seen[0][1] == tick - 1000) {
                    outcome = "ok";
                    ok++;
                } else {
                    outcome = "other";
                    other++;
                }
            }
            manager.close();
            try {
                configuration.getScheduler().stop(1, TimeUnit.SECONDS);
            } catch (final RuntimeException ignored) {
                outcome += "+stop-failed";
            }
            if (outcome.startsWith("HIT")) {
                final Map<String, String> files = new TreeMap<>();
                for (final File f : dir.listFiles()) {
                    files.put(f.getName(), new String(Files.readAllBytes(f.toPath()), UTF_8).trim().replace('\n', '|'));
                }
                detail = " files=" + files + " lineA=" + (files.toString().contains("A:") ? "kept" : "LOST");
            } else {
                clean(dir);
            }
            System.out.println("TRIAL " + label + " " + i + " lead=" + leadMicros + "us init=" + initMicros[i] + "us tick=" + stamp.format(new Date(tick))
                    + (fired ? " rolloverWall=+" + (seen[0][0] - tick) + "ms prevFileTime=tick" + (seen[0][1] - tick) + "ms currentFileTime=tick" + (seen[0][2] - tick) + "ms" : "")
                    + " " + outcome + detail);
        }
        final long[] sorted = initMicros.clone();
        Arrays.sort(sorted);
        final StringBuilder by = new StringBuilder();
        for (int b = 0; b < buckets; b++) {
            by.append(' ').append(b * (maxLeadMicros + 1) / buckets).append("us:").append(hitBy[b]).append('/').append(firedBy[b]);
        }
        System.out.println("SIG RACE " + label + " statusDebug=" + statusDebug + " load=" + load + " maxLead=" + maxLeadMicros + "us hits=" + hit + " of " + trials + " starts (fired before the tick passed: " + (hit + ok + other)
                + ", named right: " + ok + ", too late for this tick: " + late + ", scheduler errors: " + npe + ", other: " + other + ") initMedian=" + sorted[sorted.length / 2] + "us | hits/fired by lead bucket:" + by);
    }

    private static void clean(final File dir) throws IOException {
        final File[] files = dir.listFiles();
        if (files != null) {
            for (final File f : files) {
                Files.deleteIfExists(f.toPath());
            }
        }
        Files.deleteIfExists(dir.toPath());
    }

    private static void write(final RollingFileManager manager, final String text) {
        final byte[] bytes = text.getBytes(UTF_8);
        manager.write(bytes, 0, bytes.length, true);
    }
}
