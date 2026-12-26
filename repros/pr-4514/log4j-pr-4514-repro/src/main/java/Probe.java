import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.appender.FileAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;

public class Probe {

    static final String[] SCALARS = {
        "y", "Y", "yes", "Yes", "YES", "n", "N", "no", "No", "NO", "true", "True", "TRUE", "false", "False", "FALSE",
        "on", "On", "ON", "off", "Off", "OFF"
    };

    static Path dir;

    public static void main(final String[] args) throws Exception {
        dir = Paths.get(System.getProperty("outdir")).toAbsolutePath();
        Files.createDirectories(dir);
        final String mode = args[0];
        if ("scalars".equals(mode)) {
            scalars();
        } else if ("reporter".equals(mode)) {
            reporter();
        } else if ("composite".equals(mode)) {
            composite();
        } else if ("formats".equals(mode)) {
            formats();
        } else {
            throw new IllegalArgumentException(mode);
        }
    }

    static void out(final String key, final Object value) {
        System.out.println("RESULT\t" + key + "\t" + value);
    }

    static String describe(final Configuration c) {
        return c.getClass().getSimpleName() + ":" + c.getName();
    }

    static LoggerContext start(final String name, final Path file) {
        final LoggerContext ctx = new LoggerContext(name, null, file.toUri());
        ctx.start();
        return ctx;
    }

    static String additive(final Configuration c, final String logger) {
        final LoggerConfig lc = c.getLoggers().get(logger);
        return lc == null ? "MISSING" : String.valueOf(lc.isAdditive());
    }

    static void scalars() throws Exception {
        System.setProperty("probe.yes", "yes");
        final StringBuilder y = new StringBuilder();
        y.append("Configuration:\n  name: ScalarProbe\n  status: warn\n  monitorInterval: 30\n");
        y.append("  Properties:\n    Property:\n");
        for (final String[] p : new String[][] {{"country", "NO"}, {"answer", "no"}, {"switch", "on"}, {"flag", "yes"}, {"letter", "y"}, {"quoted", "\"yes\""}}) {
            y.append("      - name: ").append(p[0]).append("\n        value: ").append(p[1]).append("\n");
        }
        y.append("  Appenders:\n");
        y.append("    \"Null\":\n      - name: yes\n      - name: N2\n");
        y.append("    Failover:\n      name: FO\n      primary: N2\n      ignoreExceptions: no\n      Failovers:\n        AppenderRef:\n          ref: N2\n");
        y.append("    Rewrite:\n      name: RW\n      ignoreExceptions: no\n      AppenderRef:\n        ref: N2\n");
        y.append("    File:\n      name: F1\n      fileName: '").append(dir.resolve("f1.log").toString()).append("'\n");
        y.append("      append: yes\n      immediateFlush: off\n      createOnDemand: Yes\n      ignoreExceptions: No\n");
        y.append("      PatternLayout:\n        pattern: \"%m%n\"\n        header: yes\n        alwaysWriteExceptions: off\n");
        y.append("  Loggers:\n    Logger:\n");
        for (int i = 0; i < SCALARS.length; i++) {
            final String s = SCALARS[i];
            y.append("      - name: p.plain.").append(i).append("\n        additivity: ").append(s).append("\n");
            y.append("      - name: p.dq.").append(i).append("\n        additivity: \"").append(s).append("\"\n");
            y.append("      - name: p.sq.").append(i).append("\n        additivity: '").append(s).append("'\n");
        }
        y.append("      - name: p.sysprop\n        additivity: ${sys:probe.yes}\n");
        y.append("      - name: p.mixed\n        additivity: yEs\n");
        y.append("      - name: p.padded\n        additivity: \" yes \"\n");
        y.append("      - name: on\n        level: info\n");
        y.append("      - name: loc.yes\n        includeLocation: yes\n");
        y.append("      - name: loc.no\n        includeLocation: no\n");
        y.append("      - name: lvl.off\n        level: off\n");
        y.append("      - name: filtered\n        RegexFilter:\n          regex: \".*\"\n          useRawMsg: yes\n");
        y.append("    Root:\n      level: error\n      AppenderRef:\n        ref: yes\n");
        final Path file = dir.resolve("scalars.yaml");
        Files.write(file, y.toString().getBytes(StandardCharsets.UTF_8));
        final LoggerContext ctx = start("scalars", file);
        final Configuration c = ctx.getConfiguration();
        out("config", describe(c));
        out("monitorInterval: 30", c.getWatchManager().getIntervalSeconds());
        for (int i = 0; i < SCALARS.length; i++) {
            out("additivity: " + SCALARS[i], additive(c, "p.plain." + i));
            out("additivity: \"" + SCALARS[i] + "\"", additive(c, "p.dq." + i));
            out("additivity: '" + SCALARS[i] + "'", additive(c, "p.sq." + i));
        }
        out("additivity: ${sys:probe.yes} (=yes)", additive(c, "p.sysprop"));
        for (final String k : new String[] {"country", "answer", "switch", "flag", "letter", "quoted"}) {
            out("Property " + k + " (String value)", c.getStrSubstitutor().replace("${" + k + "}"));
        }
        out("additivity: yEs", additive(c, "p.mixed"));
        out("additivity: \" yes \"", additive(c, "p.padded"));
        final List<String> names = new ArrayList<>(c.getAppenders().keySet());
        Collections.sort(names);
        out("appender names (one is `name: yes`)", names);
        out("Root AppenderRef ref: yes", c.getRootLogger().getAppenderRefs().get(0).getRef());
        out("Root appenders attached", new ArrayList<>(c.getRootLogger().getAppenders().keySet()));
        out("Logger `name: on` stored as", c.getLoggers().containsKey("on") ? "on" : c.getLoggers().containsKey("true") ? "true" : "MISSING");
        final LoggerConfig ly = c.getLoggers().get("loc.yes");
        final LoggerConfig ln = c.getLoggers().get("loc.no");
        out("Logger includeLocation: yes", ly == null ? "MISSING" : ly.isIncludeLocation());
        out("Logger includeLocation: no", ln == null ? "MISSING" : ln.isIncludeLocation());
        final LoggerConfig lo = c.getLoggers().get("lvl.off");
        out("Logger level: off", lo == null ? "MISSING" : lo.getLevel());
        final LoggerConfig lf = c.getLoggers().get("filtered");
        out("RegexFilter useRawMsg: yes", lf == null || lf.getFilter() == null ? "MISSING" : lf.getFilter().toString());
        final Appender fo = c.getAppender("FO");
        out("Failover ignoreExceptions: no (String attribute)", fo == null ? "MISSING" : ((AbstractAppender) fo).ignoreExceptions());
        final Appender rw = c.getAppender("RW");
        out("Rewrite ignoreExceptions: no (String attribute)", rw == null ? "MISSING" : ((AbstractAppender) rw).ignoreExceptions());
        final FileAppender f = c.getAppender("F1");
        if (f == null) {
            out("File F1", "MISSING");
        } else {
            out("File append: yes", f.getManager().isAppend());
            out("File immediateFlush: off", f.getImmediateFlush());
            out("File createOnDemand: Yes", f.getManager().isCreateOnDemand());
            out("File ignoreExceptions: No", f.ignoreExceptions());
            final byte[] header = ((PatternLayout) f.getLayout()).getHeader();
            out("PatternLayout header: yes (String attribute)", header == null ? "null" : new String(header, StandardCharsets.UTF_8));
        }
        ctx.stop();
    }

    static void reporter() throws Exception {
        Files.write(Paths.get("seed.log"), "seed\n".getBytes(StandardCharsets.UTF_8));
        Files.deleteIfExists(Paths.get("app.log"));
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final String config = describe(ctx.getConfiguration());
        LogManager.getLogger("org.example.Service").debug("m");
        LogManager.getLogger("app").info("appended");
        LogManager.shutdown();
        out("config", config);
        out("app.log (additivity: yes; 2 lines = true)", read(Paths.get("app.log")));
        out("seed.log (append: yes; [seed, appended] = true)", read(Paths.get("seed.log")));
    }

    static void composite() throws Exception {
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final Configuration c = ctx.getConfiguration();
        out("config", describe(c));
        out("composite additivity: yes", additive(c, "comp.yes"));
        out("composite additivity: true", additive(c, "comp.true"));
        final LoggerConfig l = c.getLoggers().get("comp.yes");
        out("composite includeLocation: yes", l == null ? "MISSING" : l.isIncludeLocation());
        final FileAppender f = c.getAppender("CF");
        out("composite File append: yes", f == null ? "MISSING" : f.getManager().isAppend());
        LogManager.shutdown();
    }

    static void formats() throws Exception {
        final Path xml = dir.resolve("f.xml");
        Files.write(xml, ("<Configuration name=\"XmlProbe\" status=\"warn\"><Appenders><Null name=\"N\"/></Appenders><Loggers>"
                + "<Logger name=\"x.yes\" additivity=\"yes\"/><Logger name=\"x.on\" additivity=\"on\"/><Logger name=\"x.true\" additivity=\"true\"/>"
                + "<Logger name=\"x.loc\" includeLocation=\"yes\"/>"
                + "<Root level=\"error\"><AppenderRef ref=\"N\"/></Root></Loggers></Configuration>").getBytes(StandardCharsets.UTF_8));
        final Path json = dir.resolve("f.json");
        Files.write(json, ("{\"Configuration\":{\"name\":\"JsonProbe\",\"status\":\"warn\",\"Appenders\":{\"Null\":{\"name\":\"N\"}},\"Loggers\":{\"Logger\":["
                + "{\"name\":\"x.yes\",\"additivity\":\"yes\"},{\"name\":\"x.on\",\"additivity\":\"on\"},{\"name\":\"x.true\",\"additivity\":\"true\"},{\"name\":\"x.bool\",\"additivity\":true},"
                + "{\"name\":\"x.loc\",\"includeLocation\":\"yes\"}],"
                + "\"Root\":{\"level\":\"error\",\"AppenderRef\":{\"ref\":\"N\"}}}}}").getBytes(StandardCharsets.UTF_8));
        final Path props = dir.resolve("f.properties");
        Files.write(props, String.join("\n", "name = PropsProbe", "status = warn", "appender.n.type = Null", "appender.n.name = N",
                "logger.a.name = x.yes", "logger.a.additivity = yes", "logger.b.name = x.on", "logger.b.additivity = on",
                "logger.c.name = x.true", "logger.c.additivity = true", "logger.d.name = x.loc", "logger.d.includeLocation = yes",
                "rootLogger.level = error", "rootLogger.appenderRef.n.ref = N", "").getBytes(StandardCharsets.UTF_8));
        for (final Path p : Arrays.asList(xml, json, props)) {
            final String kind = p.getFileName().toString().substring(2);
            final LoggerContext ctx = start(kind, p);
            final Configuration c = ctx.getConfiguration();
            out(kind + " config", describe(c));
            for (final String n : new String[] {"x.yes", "x.on", "x.true", "x.bool"}) {
                if (!"x.bool".equals(n) || "json".equals(kind)) {
                    out(kind + " additivity " + n.substring(2), additive(c, n));
                }
            }
            final LoggerConfig l = c.getLoggers().get("x.loc");
            out(kind + " includeLocation yes", l == null ? "MISSING" : l.isIncludeLocation());
            ctx.stop();
        }
    }

    static List<String> read(final Path p) throws Exception {
        return new File(p.toString()).exists() ? Files.readAllLines(p, StandardCharsets.UTF_8) : Collections.<String>emptyList();
    }
}
