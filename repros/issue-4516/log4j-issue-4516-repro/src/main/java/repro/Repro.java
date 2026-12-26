package repro;

import java.io.File;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.log4j.Appender;
import org.apache.log4j.LogManager;
import org.apache.log4j.Logger;

public final class Repro {

    public static void main(final String[] args) throws Exception {
        final File template = new File(args[0]);
        final File dir = new File(args[1]);
        final AtomicInteger accepted = new AtomicInteger();
        final List<Socket> open = Collections.synchronizedList(new ArrayList<Socket>());
        final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        final Thread acceptor = new Thread(() -> {
            try {
                while (true) {
                    open.add(server.accept());
                    accepted.incrementAndGet();
                }
            } catch (final Exception ignored) {
                return;
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();

        final String suffix = template.getName().substring(template.getName().lastIndexOf('.'));
        final File effective = new File(dir, "log4j" + suffix);
        final String text = new String(Files.readAllBytes(template.toPath()), StandardCharsets.UTF_8)
                .replace("@DIR@", dir.getAbsolutePath())
                .replace("@PORT@", String.valueOf(server.getLocalPort()));
        Files.write(effective.toPath(), text.getBytes(StandardCharsets.UTF_8));
        System.setProperty("log4j.configuration", effective.toURI().toString());
        if (Boolean.getBoolean("repro.configurationFile")) {
            System.setProperty("log4j.configurationFile", effective.getAbsolutePath());
        }

        final Logger logger = Logger.getLogger("repro.App");
        logger.info("hello from the application");
        Thread.sleep(1500);

        System.out.println("log4j jar            : " + jarOf(Logger.class));
        System.out.println("configuration        : " + template.getName());
        final String[] names = dir.list();
        Arrays.sort(names);
        for (final String name : names) {
            if (!name.equals(effective.getName())) {
                System.out.println("file on disk         : " + name + " (" + new File(dir, name).length() + " bytes)");
            }
        }
        System.out.println("loopback connections : " + accepted.get());
        synchronized (CountingAppender.INSTANCES) {
            System.out.println("CountingAppender     : " + CountingAppender.INSTANCES.size() + " instance(s)");
            for (final CountingAppender appender : CountingAppender.INSTANCES) {
                System.out.println("  instance           : name=" + appender.getName() + " events=" + appender.events);
            }
        }
        System.out.println("root logger appenders: " + log4j1Appenders());
        System.out.println("Log4j 2 Configuration: " + log4j2Appenders());
        LogManager.shutdown();
        server.close();
    }

    private static String jarOf(final Class<?> type) {
        final String path = type.getProtectionDomain().getCodeSource().getLocation().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static List<String> log4j1Appenders() {
        final List<String> result = new ArrayList<String>();
        final Enumeration<?> appenders = Logger.getRootLogger().getAllAppenders();
        while (appenders.hasMoreElements()) {
            result.add(((Appender) appenders.nextElement()).getName());
        }
        Collections.sort(result);
        return result;
    }

    private static String log4j2Appenders() {
        try {
            final Class<?> manager = Class.forName("org.apache.logging.log4j.LogManager");
            final Object context = manager.getMethod("getContext", boolean.class).invoke(null, false);
            final Object configuration =
                    context.getClass().getMethod("getConfiguration").invoke(context);
            final Method getAppenders = configuration.getClass().getMethod("getAppenders");
            final Map<?, ?> appenders = (Map<?, ?>) getAppenders.invoke(configuration);
            final TreeSet<String> sorted = new TreeSet<String>();
            for (final Object key : appenders.keySet()) {
                sorted.add("\"" + key + "\"");
            }
            return configuration.getClass().getSimpleName() + " " + sorted;
        } catch (final ClassNotFoundException e) {
            return "n/a (no Log4j 2 on the classpath)";
        } catch (final Exception e) {
            return "error: " + e;
        }
    }
}
