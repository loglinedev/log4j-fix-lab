package repro;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

public final class Probes {

    private static Path work;

    public static void main(String[] args) throws Exception {
        String probe = args[0];
        work = Path.of(args[1]);
        Files.createDirectories(work);
        try {
            String detail = (String) Probes.class.getDeclaredMethod(probe.replace('-', '_')).invoke(null);
            System.out.println("RESULT " + probe + " " + detail);
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable t = e.getCause();
            System.out.println("RESULT " + probe + " FAIL threw " + t.getClass().getName() + ": " + oneLine(String.valueOf(t.getMessage())));
        }
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }

    private static String oneLine(String s) {
        String t = s.replace('\n', ' ').replace(work.toString(), "<work>");
        return t.length() > 220 ? t.substring(0, 220) : t;
    }

    private static String verdict(boolean ok, String detail) {
        return (ok ? "PASS " : "FAIL ") + oneLine(detail);
    }

    private static Path writeConfig(String name, String content) throws Exception {
        Path p = work.resolve(name);
        Files.writeString(p, content.replace("@WORK@", work.toString()), StandardCharsets.UTF_8);
        return p;
    }

    private static void configureFromFile(String content) throws Exception {
        Path p = writeConfig("log4j.properties", content);
        System.setProperty("log4j.configuration", p.toUri().toString());
    }

    private static String fileText(Path p) throws Exception {
        return Files.exists(p) ? Files.readString(p, StandardCharsets.UTF_8) : "<missing>";
    }

    private static String listing() throws Exception {
        try (Stream<Path> s = Files.walk(work)) {
            List<String> names = new ArrayList<>();
            s.filter(Files::isRegularFile).forEach(f -> names.add(work.relativize(f) + "(" + f.toFile().length() + "b)"));
            Collections.sort(names);
            return names.toString();
        }
    }

    static String level_servlet() throws Exception {
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.level.Servlet");
        boolean before = slf4j.isDebugEnabled();
        Class<?> servlet = Class.forName("org.apache.hadoop.log.LogLevel$Servlet");
        Method process = servlet.getDeclaredMethod("process", org.apache.log4j.Logger.class, String.class, PrintWriter.class);
        process.setAccessible(true);
        StringWriter sw = new StringWriter();
        process.invoke(null, org.apache.log4j.Logger.getLogger("repro.level.Servlet"), "DEBUG", new PrintWriter(sw, true));
        boolean after = slf4j.isDebugEnabled();
        boolean reported = sw.toString().contains("Effective Level: <b>DEBUG</b>");
        return verdict(!before && after && reported, "slf4j debug before=" + before + " after=" + after + " servlet reports DEBUG=" + reported);
    }

    static String level_direct() {
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.level.Direct");
        boolean infoBefore = slf4j.isInfoEnabled();
        org.apache.log4j.Logger.getLogger("repro.level.Direct").setLevel(org.apache.log4j.Level.OFF);
        boolean errorAfter = slf4j.isErrorEnabled();
        org.apache.log4j.Logger.getLogger("repro.level.Direct").setLevel(org.apache.log4j.Level.toLevel("DEBUG"));
        boolean debugAfter = slf4j.isDebugEnabled();
        Object effective = org.apache.log4j.Logger.getLogger("repro.level.Direct").getEffectiveLevel();
        return verdict(infoBefore && !errorAfter && debugAfter && "DEBUG".equals(String.valueOf(effective)),
                "info before=" + infoBefore + " error after OFF=" + errorAfter + " debug after DEBUG=" + debugAfter + " effective=" + effective);
    }

    static String test_set_log_level() throws Exception {
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.level.TestUtils");
        boolean before = slf4j.isDebugEnabled();
        org.apache.hadoop.test.GenericTestUtils.setLogLevel(slf4j, org.slf4j.event.Level.DEBUG);
        boolean after = slf4j.isDebugEnabled();
        return verdict(!before && after, "GenericTestUtils.setLogLevel: debug before=" + before + " after=" + after);
    }

    static String test_log_capturer() throws Exception {
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.capture");
        org.apache.hadoop.test.GenericTestUtils.LogCapturer capturer =
                org.apache.hadoop.test.GenericTestUtils.LogCapturer.captureLogs(slf4j);
        slf4j.info("captured-line-1");
        slf4j.warn("captured-line-2");
        String out = capturer.getOutput();
        capturer.stopCapturing();
        boolean ok = out.contains("captured-line-1") && out.contains("captured-line-2");
        return verdict(ok, "LogCapturer output length=" + out.length());
    }

    static String yarn_container_log_appender() throws Exception {
        configureFromFile("log4j.rootLogger=INFO,CLA\n"
                + "log4j.appender.CLA=org.apache.hadoop.yarn.ContainerLogAppender\n"
                + "log4j.appender.CLA.containerLogDir=@WORK@\n"
                + "log4j.appender.CLA.containerLogFile=syslog\n"
                + "log4j.appender.CLA.totalLogFileSize=0\n"
                + "log4j.appender.CLA.layout=org.apache.log4j.PatternLayout\n"
                + "log4j.appender.CLA.layout.ConversionPattern=%p %c: %m%n\n");
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.cla");
        slf4j.info("cla-line-1");
        slf4j.warn("cla-line-2");
        org.apache.log4j.LogManager.shutdown();
        String text = fileText(work.resolve("syslog"));
        return verdict(text.contains("cla-line-1") && text.contains("cla-line-2"), "syslog=" + (text.equals("<missing>") ? text : text.length() + " chars") + " files=" + listing());
    }

    static String yarn_container_rolling_log_appender() throws Exception {
        configureFromFile("log4j.rootLogger=INFO,CRLA\n"
                + "log4j.appender.CRLA=org.apache.hadoop.yarn.ContainerRollingLogAppender\n"
                + "log4j.appender.CRLA.containerLogDir=@WORK@\n"
                + "log4j.appender.CRLA.containerLogFile=syslog\n"
                + "log4j.appender.CRLA.maximumFileSize=300\n"
                + "log4j.appender.CRLA.maxBackupIndex=2\n"
                + "log4j.appender.CRLA.layout=org.apache.log4j.PatternLayout\n"
                + "log4j.appender.CRLA.layout.ConversionPattern=%p %c: %m%n\n");
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.crla");
        for (int i = 0; i < 40; i++) {
            slf4j.info("crla-line-" + i + " padding-padding-padding");
        }
        org.apache.log4j.LogManager.shutdown();
        String text = fileText(work.resolve("syslog"));
        boolean rolled = Files.exists(work.resolve("syslog.1"));
        return verdict(text.contains("crla-line-39") && rolled, "last line in syslog=" + text.contains("crla-line-39") + " rolled=" + rolled + " files=" + listing());
    }

    static String yarn_warning_error_metrics_appender() throws Exception {
        configureFromFile("log4j.rootLogger=INFO,EWMA\n"
                + "log4j.appender.EWMA=org.apache.hadoop.yarn.util.Log4jWarningErrorMetricsAppender\n"
                + "log4j.appender.EWMA.cleanupInterval=20\n"
                + "log4j.appender.EWMA.messageAgeLimitSeconds=300\n"
                + "log4j.appender.EWMA.maxUniqueMessages=50\n");
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.ewma");
        slf4j.warn("ewma-warn-1");
        slf4j.warn("ewma-warn-2");
        slf4j.error("ewma-error-1");
        org.apache.hadoop.yarn.util.Log4jWarningErrorMetricsAppender found =
                org.apache.hadoop.yarn.util.Log4jWarningErrorMetricsAppender.findAppender();
        if (found == null) {
            return verdict(false, "findAppender() returned null: root.getAllAppenders() does not expose the appender");
        }
        List<Long> cutoff = Collections.singletonList(0L);
        List<Integer> warnings = found.getWarningCounts(cutoff);
        List<Integer> errors = found.getErrorCounts(cutoff);
        return verdict(warnings.get(0) == 2 && errors.get(0) == 1, "warnings=" + warnings + " errors=" + errors);
    }

    static String yarn_adhoc_log_dumper() throws Exception {
        System.setProperty("yarn.log.dir", work.toString());
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.adhoc");
        boolean before = slf4j.isDebugEnabled();
        new org.apache.hadoop.yarn.util.AdHocLogDumper("repro.adhoc", "adhoc.log").dumpLogs("DEBUG", 60000);
        boolean during = slf4j.isDebugEnabled();
        slf4j.debug("adhoc-debug-line");
        String text = fileText(work.resolve("adhoc.log"));
        return verdict(!before && during && text.contains("adhoc-debug-line"),
                "debug before=" + before + " during=" + during + " adhoc.log=" + (text.equals("<missing>") ? text : text.length() + " chars"));
    }

    static String hdfs_async_rfa_appender() throws Exception {
        configureFromFile("log4j.rootLogger=INFO,stdout\n"
                + "log4j.appender.stdout=org.apache.log4j.ConsoleAppender\n"
                + "log4j.appender.stdout.layout=org.apache.log4j.PatternLayout\n"
                + "log4j.logger.repro.audit=INFO,ASYNCRFA\n"
                + "log4j.additivity.repro.audit=false\n"
                + "log4j.appender.ASYNCRFA=org.apache.hadoop.hdfs.util.AsyncRFAAppender\n"
                + "log4j.appender.ASYNCRFA.blocking=true\n"
                + "log4j.appender.ASYNCRFA.bufferSize=256\n"
                + "log4j.appender.ASYNCRFA.conversionPattern=%p %c: %m%n\n"
                + "log4j.appender.ASYNCRFA.maxFileSize=1MB\n"
                + "log4j.appender.ASYNCRFA.maxBackupIndex=2\n"
                + "log4j.appender.ASYNCRFA.fileName=@WORK@/audit.log\n");
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.audit");
        slf4j.info("audit-line-1");
        slf4j.info("audit-line-2");
        Thread.sleep(500);
        org.apache.log4j.LogManager.shutdown();
        String text = fileText(work.resolve("audit.log"));
        return verdict(text.contains("audit-line-1") && text.contains("audit-line-2"), "audit.log=" + (text.equals("<missing>") ? text : text.length() + " chars") + " files=" + listing());
    }

    static String hdfs_async_rfa_appender_rolling() throws Exception {
        configureFromFile("log4j.rootLogger=INFO,stdout\n"
                + "log4j.appender.stdout=org.apache.log4j.ConsoleAppender\n"
                + "log4j.appender.stdout.layout=org.apache.log4j.PatternLayout\n"
                + "log4j.logger.repro.audit=INFO,ASYNCRFA\n"
                + "log4j.additivity.repro.audit=false\n"
                + "log4j.appender.ASYNCRFA=org.apache.hadoop.hdfs.util.AsyncRFAAppender\n"
                + "log4j.appender.ASYNCRFA.blocking=true\n"
                + "log4j.appender.ASYNCRFA.bufferSize=16\n"
                + "log4j.appender.ASYNCRFA.conversionPattern=%p %c: %m%n\n"
                + "log4j.appender.ASYNCRFA.maxFileSize=4KB\n"
                + "log4j.appender.ASYNCRFA.maxBackupIndex=60\n"
                + "log4j.appender.ASYNCRFA.fileName=@WORK@/audit.log\n");
        final org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.audit");
        final int threads = 4;
        final int perThread = 500;
        Thread[] writers = new Thread[threads];
        for (int t = 0; t < threads; t++) {
            final int id = t;
            writers[t] = new Thread(() -> {
                for (int i = 0; i < perThread; i++) {
                    slf4j.info("audit-" + id + "-" + i);
                }
            });
            writers[t].start();
        }
        for (Thread writer : writers) {
            writer.join();
        }
        slf4j.error("audit-with-exception", new IllegalStateException("repro-exception"));
        org.apache.log4j.LogManager.shutdown();
        java.util.Set<String> seen = new java.util.HashSet<>();
        int files = 0;
        boolean exception = false;
        boolean wrongFormat = false;
        try (java.util.stream.Stream<java.nio.file.Path> stream = java.nio.file.Files.list(work)) {
            for (java.nio.file.Path file : (Iterable<java.nio.file.Path>) stream::iterator) {
                if (!file.getFileName().toString().startsWith("audit.log")) {
                    continue;
                }
                files++;
                for (String line : java.nio.file.Files.readAllLines(file)) {
                    if (line.contains("IllegalStateException: repro-exception")) {
                        exception = true;
                    }
                    if (line.contains("audit-") && !line.contains("audit-with-exception")) {
                        if (!line.startsWith("INFO repro.audit: audit-")) {
                            wrongFormat = true;
                        }
                        seen.add(line);
                    }
                }
            }
        }
        return verdict(seen.size() == threads * perThread && files > 1 && exception && !wrongFormat,
                "distinct lines=" + seen.size() + " of " + (threads * perThread) + " files=" + files
                        + " exception written=" + exception + " wrong format=" + wrongFormat);
    }

    static String mapred_tasklog_sync() throws Exception {
        configureFromFile("log4j.rootLogger=INFO,CLA\n"
                + "log4j.appender.CLA=org.apache.hadoop.yarn.ContainerLogAppender\n"
                + "log4j.appender.CLA.containerLogDir=@WORK@\n"
                + "log4j.appender.CLA.containerLogFile=syslog\n"
                + "log4j.appender.CLA.totalLogFileSize=0\n"
                + "log4j.appender.CLA.layout=org.apache.log4j.PatternLayout\n"
                + "log4j.appender.CLA.layout.ConversionPattern=%p %c: %m%n\n");
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.tasklog");
        slf4j.info("tasklog-line-1");
        org.apache.hadoop.mapred.TaskLog.syncLogs();
        int appenders = 0;
        int flushable = 0;
        Enumeration<?> all = org.apache.log4j.Logger.getRootLogger().getAllAppenders();
        while (all.hasMoreElements()) {
            Object appender = all.nextElement();
            appenders++;
            if (appender instanceof java.io.Flushable) {
                flushable++;
            }
        }
        int loggers = 0;
        Enumeration<?> current = org.apache.log4j.Logger.getRootLogger().getLoggerRepository().getCurrentLoggers();
        while (current.hasMoreElements()) {
            current.nextElement();
            loggers++;
        }
        return verdict(flushable == 1 && loggers > 0,
                "syncLogs returned; root appenders=" + appenders + " flushable=" + flushable + " current loggers=" + loggers);
    }

    static String httpfs_configure_and_watch() throws Exception {
        String template = "log4j.rootLogger=%s,F\n"
                + "log4j.appender.F=org.apache.log4j.FileAppender\n"
                + "log4j.appender.F.File=@WORK@/httpfs.log\n"
                + "log4j.appender.F.layout=org.apache.log4j.PatternLayout\n"
                + "log4j.appender.F.layout.ConversionPattern=%%p %%c: %%m%%n\n";
        Path config = writeConfig("httpfs-log4j.properties", String.format(template, "INFO"));
        org.apache.log4j.LogManager.resetConfiguration();
        org.apache.log4j.PropertyConfigurator.configureAndWatch(config.toString(), 1000);
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.httpfs");
        slf4j.info("httpfs-line-1");
        boolean written = fileText(work.resolve("httpfs.log")).contains("httpfs-line-1");
        boolean debugBefore = slf4j.isDebugEnabled();
        Thread.sleep(1500);
        writeConfig("httpfs-log4j.properties", String.format(template, "DEBUG"));
        config.toFile().setLastModified(System.currentTimeMillis() + 5000);
        boolean debugAfter = false;
        for (int i = 0; i < 16 && !debugAfter; i++) {
            Thread.sleep(500);
            debugAfter = slf4j.isDebugEnabled();
        }
        return verdict(written && !debugBefore && debugAfter, "file written=" + written + " debug before=" + debugBefore + " debug after edit=" + debugAfter);
    }

    static String httpfs_configure_properties() throws Exception {
        Properties props = new Properties();
        props.setProperty("log4j.rootLogger", "DEBUG,F");
        props.setProperty("log4j.appender.F", "org.apache.log4j.FileAppender");
        props.setProperty("log4j.appender.F.File", new File(work.toFile(), "props.log").getAbsolutePath());
        props.setProperty("log4j.appender.F.layout", "org.apache.log4j.PatternLayout");
        props.setProperty("log4j.appender.F.layout.ConversionPattern", "%p %c: %m%n");
        org.apache.log4j.LogManager.resetConfiguration();
        org.apache.log4j.PropertyConfigurator.configure(props);
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.props");
        slf4j.debug("props-line-1");
        String text = fileText(work.resolve("props.log"));
        return verdict(text.contains("props-line-1"), "props.log=" + (text.equals("<missing>") ? text : text.length() + " chars"));
    }

    static String httpfs_configure_properties_after_start() throws Exception {
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.props");
        boolean before = slf4j.isDebugEnabled();
        Properties props = new Properties();
        props.setProperty("log4j.rootLogger", "DEBUG,F");
        props.setProperty("log4j.appender.F", "org.apache.log4j.FileAppender");
        props.setProperty("log4j.appender.F.File", new File(work.toFile(), "props.log").getAbsolutePath());
        props.setProperty("log4j.appender.F.layout", "org.apache.log4j.PatternLayout");
        props.setProperty("log4j.appender.F.layout.ConversionPattern", "%p %c: %m%n");
        org.apache.log4j.LogManager.resetConfiguration();
        org.apache.log4j.PropertyConfigurator.configure(props);
        boolean after = slf4j.isDebugEnabled();
        slf4j.debug("props-line-1");
        slf4j.error("props-line-2");
        String text = fileText(work.resolve("props.log"));
        return verdict(!before && after && text.contains("props-line-1"), "debug before=" + before + " after=" + after + " debug line on disk=" + text.contains("props-line-1") + " error line on disk=" + text.contains("props-line-2"));
    }

    static String distributedshell_property_helper() throws Exception {
        Path custom = writeConfig("custom-log4j.properties", "log4j.rootLogger=DEBUG,stdout,F\n"
                + "log4j.appender.F=org.apache.log4j.FileAppender\n"
                + "log4j.appender.F.File=@WORK@/ds.log\n"
                + "log4j.appender.F.layout=org.apache.log4j.PatternLayout\n"
                + "log4j.appender.F.layout.ConversionPattern=%p %c: %m%n\n");
        org.slf4j.Logger slf4j = org.slf4j.LoggerFactory.getLogger("repro.ds");
        boolean before = slf4j.isDebugEnabled();
        org.apache.hadoop.yarn.applications.distributedshell.Log4jPropertyHelper.updateLog4jConfiguration(Probes.class, custom.toString());
        boolean after = slf4j.isDebugEnabled();
        slf4j.debug("ds-line-1");
        slf4j.error("ds-line-2");
        String text = fileText(work.resolve("ds.log"));
        return verdict(!before && text.contains("ds-line-1"), "debug before=" + before + " after=" + after + " ds.log=" + (text.equals("<missing>") ? text : text.length() + " chars") + " error line on disk=" + text.contains("ds-line-2"));
    }
}
