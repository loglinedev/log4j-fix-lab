package org.apache.logging.log4j.core.appender.rolling;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.TreeMap;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.apache.logging.log4j.core.config.NullConfiguration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.core.util.CronExpression;

public final class Issue4527DirectCall {

    private static final String DAILY = "0 0 0 * * ?";

    public static void main(final String[] args) throws Exception {
        final File base = new File(args[0]);
        defaultStrategy(new File(base, "T1"));
        directWrite(new File(base, "T2"));
    }

    private static TriggeringPolicy policy(final NullConfiguration configuration) {
        return CompositeTriggeringPolicy.createPolicy(
                CronTriggeringPolicy.createPolicy(configuration, "false", DAILY),
                SizeBasedTriggeringPolicy.createPolicy("1"));
    }

    private static void write(final RollingFileManager manager, final String text) {
        final byte[] bytes = text.getBytes(UTF_8);
        manager.write(bytes, 0, bytes.length, true);
    }

    private static void writeAndRollBySize(final RollingFileManager manager, final String text) {
        write(manager, text);
        manager.checkRollover(Log4jLogEvent.newBuilder().build());
    }

    private static Map<String, String> read(final File dir) throws Exception {
        final Map<String, String> files = new TreeMap<>();
        for (final File f : dir.listFiles()) {
            files.put(f.getName(), new String(Files.readAllBytes(f.toPath()), UTF_8));
        }
        return files;
    }

    private static void defaultStrategy(final File dir) throws Exception {
        Files.createDirectories(dir.toPath());
        final NullConfiguration configuration = new NullConfiguration();
        final CronExpression cron = new CronExpression(DAILY);
        final Date today = cron.getPrevFireTime(new Date());
        final Date yesterday = cron.getPrevFireTime(today);
        final RollingFileAppender appender = RollingFileAppender.newBuilder()
                .setName("t1")
                .setFileName(new File(dir, "test.log").getPath())
                .setFilePattern(new File(dir, "test-%d{yyyy-MM-dd}-%i.log").getPath())
                .setPolicy(policy(configuration))
                .setStrategy(DefaultRolloverStrategy.newBuilder().setMax("2").setConfig(configuration).build())
                .setLayout(PatternLayout.createDefaultLayout())
                .setConfiguration(configuration)
                .build();
        appender.start();
        try {
            final RollingFileManager manager = appender.getManager();
            write(manager, "yesterday");
            manager.rollover(cron.getPrevFireTime(today), today);
            writeAndRollBySize(manager, "today 1");
            writeAndRollBySize(manager, "today 2");
        } finally {
            appender.stop();
            configuration.stop();
        }
        final SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
        final Map<String, String> expected = new TreeMap<>();
        expected.put("test.log", "");
        expected.put("test-" + format.format(yesterday) + "-1.log", "yesterday");
        expected.put("test-" + format.format(today) + "-1.log", "today 1");
        expected.put("test-" + format.format(today) + "-2.log", "today 2");
        final Map<String, String> actual = read(dir);
        System.out.println("T1 DefaultRolloverStrategy max=2, daily cron, manager.rollover(yesterday 00:00, today 00:00), then two size rollovers");
        System.out.println("  expected: " + expected);
        System.out.println("  actual:   " + actual);
        System.out.println("SIG T1 " + (expected.equals(actual) ? "names as expected" : "NAMES DIFFER") + " yesterdayKept="
                + actual.containsValue("yesterday"));
    }

    private static void directWrite(final File dir) throws Exception {
        Files.createDirectories(dir.toPath());
        final NullConfiguration configuration = new NullConfiguration();
        final CronExpression cron = new CronExpression(DAILY);
        final Date tomorrow = cron.getNextValidTimeAfter(new Date());
        final RollingFileAppender appender = RollingFileAppender.newBuilder()
                .setName("t2")
                .setFilePattern(new File(dir, "test-%d{yyyy-MM-dd}-%i.log").getPath())
                .setPolicy(policy(configuration))
                .setLayout(PatternLayout.createDefaultLayout())
                .setConfiguration(configuration)
                .build();
        appender.start();
        try {
            final RollingFileManager manager = appender.getManager();
            write(manager, "today");
            manager.rollover(cron.getPrevFireTime(tomorrow), tomorrow);
            writeAndRollBySize(manager, "tomorrow 1");
            writeAndRollBySize(manager, "tomorrow 2");
            write(manager, "tomorrow 3");
        } finally {
            appender.stop();
            configuration.stop();
        }
        final Map<String, String> actual = read(dir);
        final String todayName = "test-" + new SimpleDateFormat("yyyy-MM-dd").format(new Date()) + "-1.log";
        System.out.println("T2 DirectWriteRolloverStrategy, daily cron, manager.rollover(today 00:00, tomorrow 00:00), then two size rollovers and one more write");
        System.out.println("  expected: 4 files, " + todayName + "=today, each later write in a file of its own");
        System.out.println("  actual:   " + actual);
        System.out.println("SIG T2 files=" + actual.size() + "/4 " + (actual.size() == 4 && "today".equals(actual.get(todayName)) ? "as expected" : "FILES DIFFER"));
    }
}
