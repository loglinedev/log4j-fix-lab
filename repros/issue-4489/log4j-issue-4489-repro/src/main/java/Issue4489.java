import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * Issue #4489, the reporter's reproduction first, statement for statement, then each line of the issue's log block.
 * The events at 0 ms in the issue's log block are sent at 1 ms here, because {@code Log4jLogEvent.Builder} replaces
 * a zero time with the clock time; the custom-clock case keeps the issue's exact -1,-1,0,-1.
 */
public class Issue4489 {

    static LogEvent event(final long millis) {
        return Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("m"))
                .setTimeMillis(millis)
                .build();
    }

    static List<String> onFreshThread(final Appender appender, final long... millis) throws InterruptedException {
        final List<String> observed = new ArrayList<>();
        final Thread thread = new Thread(() -> {
            for (final long t : millis) {
                final String text = new String(appender.getLayout().toByteArray(event(t)), StandardCharsets.UTF_8);
                observed.add(text.trim().isEmpty() ? "<empty>" : text.trim());
            }
        });
        thread.start();
        thread.join();
        return observed;
    }

    static void line(final String name, final String expected, final String observed) {
        System.out.println((expected.equals(observed) ? "PASS" : "FAIL") + " | " + name + " | expected=" + expected
                + " | observed=" + observed);
    }

    public static void main(final String[] args) throws Exception {
        System.setProperty("log4j2.configurationFile", "issue4489.xml");
        System.setProperty("log4j2.clock", "ScriptedClock");
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        System.out.println("log4j-core " + Log4jLogEvent.class.getPackage().getImplementationVersion()
                + " | log4j2.instantFormatter=" + System.getProperty("log4j2.instantFormatter", "<default>")
                + " | log4j2.enableThreadlocals=" + System.getProperty("log4j2.enableThreadlocals", "<default>"));

        final Appender app = ctx.getConfiguration().getAppender("MS");
        final LogEvent event = Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("m"))
                .setTimeMillis(-1)
                .build();
        final String[] printed = new String[1];
        final Thread t = new Thread(() ->
                printed[0] = "[" + new String(app.getLayout().toByteArray(event), StandardCharsets.UTF_8) + "]");
        t.start();
        t.join();
        line("R1 reporter's code: %d{HH:mm:ss.SSS}{UTC}, setTimeMillis(-1), new thread", "[23:59:59.999]", printed[0]);

        line(
                "R2 reporter's second case: %d{HH:mm:ss}{UTC}, setTimeMillis(-1000), new thread",
                "[23:59:59]",
                onFreshThread(ctx.getConfiguration().getAppender("S"), -1000).toString().replace("<empty>", ""));

        line(
                "L1 %d{HH:mm:ss.SSS}{UTC}, events -1,-1,1,-1 ms",
                "[23:59:59.999, 23:59:59.999, 00:00:00.001, 23:59:59.999]",
                onFreshThread(app, -1, -1, 1, -1).toString());
        line(
                "L2 %d{DEFAULT}{UTC}, -1 ms",
                "[1969-12-31 23:59:59,999]",
                onFreshThread(ctx.getConfiguration().getAppender("DEFAULT"), -1).toString());
        line(
                "L3 %d{HH:mm:ss}{UTC}, events -1000,-1000,1,-1000 ms",
                "[23:59:59, 23:59:59, 00:00:00, 23:59:59]",
                onFreshThread(ctx.getConfiguration().getAppender("S"), -1000, -1000, 1, -1000).toString());
        line(
                "L4 %d{yyyy-MM-dd HH:mm}{UTC}, -1000 ms",
                "[1969-12-31 23:59]",
                onFreshThread(ctx.getConfiguration().getAppender("MINUTE"), -1000).toString());
        line(
                "L5 JsonTemplateLayout timestamp HH:mm:ss.SSS UTC, -1 ms",
                "[{\"t\":\"23:59:59.999\"}]",
                onFreshThread(ctx.getConfiguration().getAppender("JSON"), -1).toString());
        line(
                "L6 %d{HH:mm:ss}{UTC}, -500 ms",
                "[23:59:59]",
                onFreshThread(ctx.getConfiguration().getAppender("S"), -500).toString());
        line(
                "L7 %d{UNIX_MILLIS}, -1 ms",
                "[-1]",
                onFreshThread(ctx.getConfiguration().getAppender("UNIX_MILLIS"), -1).toString());

        final Logger logger = LogManager.getLogger("clock");
        final long[] clockTimes = {-1, -1, 0, -1};
        final String[] messages = {"a", "b", "c", "d"};
        final Thread clockThread = new Thread(() -> {
            for (int i = 0; i < clockTimes.length; i++) {
                ScriptedClock.now = clockTimes[i];
                logger.info(messages[i]);
            }
        });
        clockThread.start();
        clockThread.join();
        ctx.stop();
        final List<String> fileLines = Files.readAllLines(Paths.get("target/issue4489-clock.log"));
        line(
                "L8 custom clock returning -1,-1,0,-1 ms, Logger.info to File %d{HH:mm:ss.SSS}{UTC}|%m",
                "[23:59:59.999|a, 23:59:59.999|b, 00:00:00.000|c, 23:59:59.999|d]",
                fileLines.toString());
    }
}
