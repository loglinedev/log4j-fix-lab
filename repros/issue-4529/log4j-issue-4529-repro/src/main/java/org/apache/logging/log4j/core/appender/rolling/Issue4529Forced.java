package org.apache.logging.log4j.core.appender.rolling;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.apache.logging.log4j.core.config.ConfigurationScheduler;
import org.apache.logging.log4j.core.config.CronScheduledFuture;
import org.apache.logging.log4j.core.config.NullConfiguration;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.core.util.CronExpression;

public final class Issue4529Forced {

    public static void main(final String[] args) throws Exception {
        final File dir = new File(args[0]);
        Files.createDirectories(dir.toPath());
        final SimpleDateFormat stamp = new SimpleDateFormat("HH:mm:ss.SSS");
        final SimpleDateFormat name = new SimpleDateFormat("HHmmss");
        final ScheduledExecutorService spare = Executors.newSingleThreadScheduledExecutor();
        final ScheduledFuture<?> never = spare.schedule(new Runnable() {
            @Override
            public void run() {}
        }, 1, TimeUnit.HOURS);
        final AtomicReference<Date> fireTime = new AtomicReference<>();
        final AtomicReference<Thread> fire = new AtomicReference<>();
        final ConfigurationScheduler scheduler = new ConfigurationScheduler() {
            @Override
            @SuppressWarnings({"unchecked", "rawtypes"})
            public CronScheduledFuture<?> scheduleWithCron(
                    final CronExpression cronExpression, final Date startDate, final Runnable command) {
                fireTime.set(cronExpression.getNextValidTimeAfter(startDate));
                final long runTime = fireTime.get().getTime() + 50;
                final Thread thread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        while (System.currentTimeMillis() < runTime) {
                            LockSupport.parkUntil(runTime);
                        }
                        command.run();
                    }
                });
                fire.set(thread);
                thread.start();
                while (thread.isAlive() && thread.getState() != Thread.State.BLOCKED) {
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
                }
                return new CronScheduledFuture(never, fireTime.get());
            }
        };
        final NullConfiguration configuration = new NullConfiguration() {
            @Override
            public ConfigurationScheduler getScheduler() {
                return scheduler;
            }
        };
        final CronExpression everySecond = new CronExpression("* * * * * ?");
        final CronTriggeringPolicy policy = CronTriggeringPolicy.createPolicy(configuration, "false", everySecond.getCronExpression());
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
        final long[] first = new long[3];
        manager.addRolloverListener(new RolloverListener() {
            @Override
            public void rolloverTriggered(final String fileName) {
                if (first[0] == 0) {
                    first[0] = System.currentTimeMillis();
                    first[1] = manager.getPatternProcessor().getPrevFileTime();
                    first[2] = manager.getPatternProcessor().getCurrentFileTime();
                }
            }

            @Override
            public void rolloverComplete(final String fileName) {}
        });
        write(manager, "A: written before the first fire\n");
        manager.initialize();
        fire.get().join(5000);
        final Date fired = fireTime.get();
        write(manager, "B: written after the first fire\n");
        final Date next = new Date(fired.getTime() + 1000);
        manager.rollover(everySecond.getPrevFireTime(next), next);
        write(manager, "C: written after the second fire\n");
        manager.close();
        spare.shutdownNow();

        final Map<String, String> files = new TreeMap<>();
        for (final File f : dir.listFiles()) {
            files.put(f.getName(), new String(Files.readAllBytes(f.toPath()), UTF_8).trim());
        }
        final String expectedFirst = "app-" + name.format(new Date(fired.getTime() - 1000)) + ".log";
        final String expectedSecond = "app-" + name.format(fired) + ".log";
        System.out.println("first fire scheduled for " + stamp.format(fired) + ", run 50 ms late, before scheduleWithCron() returned");
        System.out.println("first rollover: wall=" + stamp.format(new Date(first[0])) + " prevFileTime=" + stamp.format(new Date(first[1]))
                + " currentFileTime=" + stamp.format(new Date(first[2])));
        System.out.println("second rollover: the call the policy makes on a normal fire, manager.rollover(" + stamp.format(fired) + ", " + stamp.format(next) + ")");
        System.out.println("  | rollover | content | expected name | actual |");
        System.out.println("  |---|---|---|---|");
        System.out.println("  | first fire | A | " + expectedFirst + " | " + holder(files, "A:") + " |");
        System.out.println("  | second fire | B | " + expectedSecond + " | " + holder(files, "B:") + " |");
        System.out.println("  files: " + files);
        final boolean firstRight = first[1] == fired.getTime() - 1000;
        System.out.println("SIG FORCED firstArchiveNamedAfter=" + (firstRight ? "ended-period(expected)" : first[1] == fired.getTime() ? "NEW-PERIOD" : "other:" + stamp.format(new Date(first[1])))
                + " lineA=" + (holder(files, "A:").startsWith("none") ? "LOST" : "kept") + " files=" + files.keySet());
    }

    private static String holder(final Map<String, String> files, final String prefix) {
        for (final Map.Entry<String, String> e : files.entrySet()) {
            if (e.getValue().contains(prefix)) {
                return e.getKey();
            }
        }
        return "none: the line is in no file";
    }

    private static void write(final RollingFileManager manager, final String text) {
        final byte[] bytes = text.getBytes(UTF_8);
        manager.write(bytes, 0, bytes.length, true);
    }
}
