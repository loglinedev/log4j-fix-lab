import java.io.File;
import java.net.URI;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.config.builder.api.ConfigurationBuilder;
import org.apache.logging.log4j.core.config.builder.api.ConfigurationBuilderFactory;
import org.apache.logging.log4j.core.config.builder.impl.BuiltConfiguration;

public final class ShutdownRepro {

    static final long FLUSH_MILLIS = 2_000L;
    static final long WATCHDOG_MILLIS = 20_000L;
    static volatile long exitNanos;
    static final CountDownLatch FLUSH_DONE = new CountDownLatch(1);

    public static void main(final String[] args) throws Exception {
        final String path = args[0];
        final boolean slow = "slow".equals(args[1]);
        final File a = new File(args[2]);
        final File b = new File(args[3]);
        final Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(WATCHDOG_MILLIS);
            } catch (final InterruptedException e) {
                return;
            }
            System.out.println("WATCHDOG halted the JVM after " + WATCHDOG_MILLIS + " ms");
            System.out.flush();
            Runtime.getRuntime().halt(99);
        });
        watchdog.setDaemon(true);
        watchdog.start();

        final ClassLoader loader = ShutdownRepro.class.getClassLoader();
        final LoggerContext ctx;
        switch (path) {
            case "auto":
                ctx = (LoggerContext) LogManager.getContext(false);
                break;
            case "getcontext-uri":
                ctx = (LoggerContext) LogManager.getContext(loader, false, a.toURI());
                break;
            case "initialize-location":
                ctx = Configurator.initialize("repro", loader, a.toURI().toString());
                break;
            case "initialize-source":
                ctx = Configurator.initialize(loader, ConfigurationSource.fromUri(a.toURI()));
                break;
            case "initialize-two-uris":
                ctx = Configurator.initialize("repro", loader, Arrays.<URI>asList(a.toURI(), b.toURI()), null);
                break;
            case "initialize-builder":
                final ConfigurationBuilder<BuiltConfiguration> builder =
                        ConfigurationBuilderFactory.newConfigurationBuilder();
                builder.setConfigurationName("Repro4520Builder");
                builder.setShutdownTimeout(5_000L, TimeUnit.MILLISECONDS);
                builder.add(builder.newRootLogger(Level.INFO));
                ctx = Configurator.initialize(loader, builder.build());
                break;
            case "restart-noarg":
                ctx = (LoggerContext) LogManager.getContext(false);
                ctx.stop();
                ctx.start();
                break;
            case "reconfigure-to-b":
                ctx = (LoggerContext) LogManager.getContext(false);
                ctx.setConfigLocation(b.toURI());
                break;
            case "reconfigure-to-disabled":
                ctx = (LoggerContext) LogManager.getContext(false);
                ctx.setConfigLocation(new File(b.getParentFile(), "config-c.xml").toURI());
                break;
            default:
                throw new IllegalArgumentException(path);
        }
        final Configuration config = ctx.getConfiguration();
        System.out.println("CONFIG path=" + path + " name=" + config.getName() + " class="
                + config.getClass().getSimpleName() + " shutdownTimeoutMillis=" + config.getShutdownTimeoutMillis()
                + " hookEnabled=" + config.isShutdownHookEnabled() + " state=" + ctx.getState());
        final Probe probe = new Probe(slow);
        probe.start();
        config.addAppender(probe);
        config.getRootLogger().addAppender(probe, null, null);
        ctx.updateLoggers();
        LogManager.getLogger(ShutdownRepro.class).info("one event");
        System.out.println("EVENTS seen by the probe=" + probe.events);
        if (slow) {
            final Thread flush = new Thread(() -> {
                try {
                    Thread.sleep(FLUSH_MILLIS);
                } catch (final InterruptedException e) {
                    return;
                }
                FLUSH_DONE.countDown();
            });
            flush.setDaemon(true);
            flush.start();
        }
        System.out.flush();
        exitNanos = System.nanoTime();
        System.exit(0);
    }

    static final class Probe extends AbstractAppender {

        private final boolean slow;
        volatile int events;

        Probe(final boolean slow) {
            super("Probe", null, null, true, Property.EMPTY_ARRAY);
            this.slow = slow;
        }

        @Override
        public void append(final LogEvent event) {
            events++;
        }

        @Override
        public boolean stop(final long timeout, final TimeUnit timeUnit) {
            if (exitNanos != 0L) {
                final long millis = timeUnit == null ? timeout : timeUnit.toMillis(timeout);
                System.out.println("STOP timeout=" + millis + " thread=" + Thread.currentThread().getName());
                if (slow) {
                    boolean flushed = FLUSH_DONE.getCount() == 0;
                    if (!flushed && millis > 0) {
                        try {
                            flushed = FLUSH_DONE.await(millis, TimeUnit.MILLISECONDS);
                        } catch (final InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    System.out.println("FLUSHED=" + flushed + " (background work needs " + FLUSH_MILLIS + " ms)");
                }
                System.out.println("EXIT_PHASE_MS=" + (System.nanoTime() - exitNanos) / 1_000_000L);
                System.out.flush();
            }
            return super.stop(timeout, timeUnit);
        }
    }
}
