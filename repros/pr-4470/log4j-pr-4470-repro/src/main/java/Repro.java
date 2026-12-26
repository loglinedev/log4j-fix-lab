import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.spi.ExtendedLogger;
import org.apache.logging.log4j.spi.ExtendedLoggerWrapper;

public class Repro {

    private static final StackTraceElement EXPLICIT =
            new StackTraceElement("com.example.Caller", "explicitMethod", "Caller.java", 4242);

    private static final StackTraceElement NESTED =
            new StackTraceElement("com.example.Caller", "nestedMethod", "Caller.java", 4243);

    static final class RecordingAppender extends AbstractAppender {
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch blocked = new CountDownLatch(1);
        final Map<String, String> sources = new ConcurrentHashMap<>();
        final Map<String, String> threads = new ConcurrentHashMap<>();

        RecordingAppender() {
            super("recording", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(final LogEvent event) {
            final String text = event.getMessage().getFormattedMessage();
            if (text.equals("block")) {
                blocked.countDown();
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            if (text.startsWith("case-")) {
                final StackTraceElement source = event.getSource();
                sources.put(
                        text,
                        source == null
                                ? "null"
                                : source.getClassName() + "." + source.getMethodName() + ":" + source.getLineNumber());
                threads.put(text, Thread.currentThread().getName());
            }
        }
    }

    static final class NestingAppender extends AbstractAppender {
        private final Logger logger;
        private final Thread callerThread;

        NestingAppender(final Logger logger, final Thread callerThread) {
            super("nesting", null, null, true, Property.EMPTY_ARRAY);
            this.logger = logger;
            this.callerThread = callerThread;
        }

        @Override
        public void append(final LogEvent event) {
            if (Thread.currentThread() == callerThread
                    && "case-explicit".equals(event.getMessage().getFormattedMessage())) {
                logger.atInfo().withLocation(NESTED).log("case-nested");
            }
        }
    }

    public static void main(final String[] args) throws Exception {
        final Logger logger = LogManager.getLogger(Repro.class);
        final Logger wrapper =
                new ExtendedLoggerWrapper((ExtendedLogger) logger, logger.getName(), logger.getMessageFactory());
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration config = context.getConfiguration();
        final RecordingAppender appender = new RecordingAppender();
        appender.start();
        config.addAppender(appender);
        config.getRootLogger().addAppender(appender, null, null);
        final NestingAppender nesting = new NestingAppender(logger, Thread.currentThread());
        nesting.start();
        config.addAppender(nesting);
        config.getRootLogger().addAppender(nesting, null, null);
        context.updateLoggers();

        System.out.println("info logger=" + logger.getClass().getName() + " threadlocals="
                + System.getProperty("log4j2.enableThreadlocals", "default"));
        final int wrapperEnqueuedLine = new Throwable().getStackTrace()[0].getLineNumber() + 1;
        wrapper.info("case-wrapper-enqueued");
        logger.info("block");
        appender.blocked.await(10, TimeUnit.SECONDS);
        for (int i = 0; i < 300; i++) {
            logger.info("filler {}", i);
        }
        final int classicLine = new Throwable().getStackTrace()[0].getLineNumber() + 1;
        logger.info("case-classic");
        final int builderLine = new Throwable().getStackTrace()[0].getLineNumber() + 1;
        logger.atInfo().log("case-builder");
        logger.atInfo().withLocation(EXPLICIT).log("case-explicit");
        final int wrapperLine = new Throwable().getStackTrace()[0].getLineNumber() + 1;
        wrapper.info("case-wrapper");
        appender.release.countDown();
        LogManager.shutdown();

        check(appender, "case-wrapper-enqueued", "Repro.main:" + wrapperEnqueuedLine, false);
        check(appender, "case-classic", "Repro.main:" + classicLine, true);
        check(appender, "case-builder", "Repro.main:" + builderLine, true);
        check(appender, "case-explicit", "com.example.Caller.explicitMethod:4242", true);
        check(appender, "case-nested", "com.example.Caller.nestedMethod:4243", true);
        check(appender, "case-wrapper", "Repro.main:" + wrapperLine, true);
    }

    private static void check(
            final RecordingAppender appender, final String key, final String expected, final boolean callerThread) {
        final String observed = appender.sources.getOrDefault(key, "<not delivered>");
        final String thread = appender.threads.getOrDefault(key, "<none>");
        final boolean routeOk = thread.equals(Thread.currentThread().getName()) == callerThread;
        System.out.println((observed.equals(expected) && routeOk ? "PASS " : "FAIL ") + key + " expected=" + expected
                + " route=" + (callerThread ? "caller-thread" : "background-thread") + " observed=" + observed
                + " thread=" + thread);
    }
}
