package probe;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.binder.logging.Log4j2Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

public class Saturate {
    public static void main(String[] args) throws Exception {
        int events = Integer.parseInt(args[0]);
        String file = System.getProperty("probe.file");
        List<String> status = new CopyOnWriteArrayList<>();
        StatusLogger.getLogger().registerListener(new StatusListener() {
            @Override
            public void log(StatusData data) {
                status.add(data.getLevel() + " " + data.getMessage().getFormattedMessage());
            }

            @Override
            public Level getStatusLevel() {
                return Level.TRACE;
            }

            @Override
            public void close() {}
        });
        Logger logger = LogManager.getLogger("probe.Saturate");
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        String micrometer;
        try {
            new Log4j2Metrics().bindTo(registry);
            micrometer = "bound";
        } catch (Throwable t) {
            micrometer = "FAILED " + t;
        }
        for (int i = 0; i < events; i++) {
            logger.info("event {}", i);
        }
        System.out.println("SENT " + events);
        MBeanServer server = ManagementFactory.getPlatformMBeanServer();
        Set<ObjectName> names = server.queryNames(new ObjectName("org.apache.logging.log4j2:*"), null);
        System.out.println("JMX_MBEANS " + names.size());
        for (ObjectName name : names) {
            StringBuilder attributes = new StringBuilder();
            for (MBeanAttributeInfo info : server.getMBeanInfo(name).getAttributes()) {
                attributes.append(info.getName()).append(' ');
            }
            System.out.println("JMX " + name.getKeyProperty("type") + "/" + name.getKeyProperty("component") + " attributes: " + attributes.toString().trim());
        }
        Counter info = registry.find("log4j2.events").tag("level", "info").counter();
        System.out.println("MICROMETER " + micrometer + " log4j2.events{level=info}=" + (info == null ? "none" : (long) info.count())
                + " meters=" + registry.getMeters().stream().map(m -> m.getId().getName()).distinct().toList());
        System.out.println("REFLECTION discardCount=" + discardCountByReflection());
        LogManager.shutdown();
        if (file != null) {
            long delivered;
            try (Stream<String> lines = Files.lines(Path.of(file))) {
                delivered = lines.count();
            }
            System.out.println("DELIVERED " + delivered);
            System.out.println("LOST " + (events - delivered));
        }
        List<String> relevant = status.stream().filter(s -> s.toLowerCase().contains("discard") || s.startsWith("ERROR")).toList();
        System.out.println("STATUS_LINES_TOTAL " + status.size() + " STATUS_ERROR_OR_DISCARD " + relevant.size());
        relevant.stream().limit(6).forEach(s -> System.out.println("STATUS " + s.substring(0, Math.min(200, s.length()))));
    }

    private static String discardCountByReflection() {
        try {
            Object context = LogManager.getContext(false);
            Object configuration = context.getClass().getMethod("getConfiguration").invoke(context);
            Object delegate = configuration.getClass().getMethod("getAsyncLoggerConfigDelegate").invoke(configuration);
            Field field = delegate.getClass().getDeclaredField("asyncQueueFullPolicy");
            field.setAccessible(true);
            Object policy = field.get(delegate);
            Class<?> discarding = Class.forName("org.apache.logging.log4j.core.async.DiscardingAsyncQueueFullPolicy");
            Class<?> policyType = Class.forName("org.apache.logging.log4j.core.async.AsyncQueueFullPolicy");
            Method method = discarding.getMethod("getDiscardCount", policyType);
            return policy.getClass().getSimpleName() + " " + method.invoke(null, policy);
        } catch (Throwable t) {
            return "unreachable (" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")";
        }
    }
}
