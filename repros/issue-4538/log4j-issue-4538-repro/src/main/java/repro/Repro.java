package repro;

import com.datastax.driver.core.Cluster;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.db.AbstractDatabaseAppender;
import org.apache.logging.log4j.core.config.Configuration;

public final class Repro {

    private static final String[] NAMES = {"FILE", "CASSANDRA", "SOCKET", "KAFKA"};
    private static final String[] LATE_HOSTS = {"late.cassandra.test", "late.collector.test", "late.kafka.test"};
    private static final AtomicInteger TCP_LINES = new AtomicInteger();
    private static final AtomicInteger TCP_ACCEPTED = new AtomicInteger();
    private static Path appLog;

    private Repro() {}

    public static void main(final String[] args) throws Exception {
        final long hardCapSeconds = Long.getLong("repro.hardCapSeconds", 60);
        final Thread cap = new Thread(() -> {
            try {
                TimeUnit.SECONDS.sleep(hardCapSeconds);
            } catch (final InterruptedException e) {
                return;
            }
            System.out.println("HARD CAP: " + hardCapSeconds + " s reached, halting");
            Runtime.getRuntime().halt(4);
        });
        cap.setDaemon(true);
        cap.start();

        NameTable.writeHostsFile();
        System.out.println("java " + System.getProperty("java.version") + " · resolver path: "
                + System.getProperty("repro.resolverPath"));
        System.out.println("lookup late.cassandra.test before: " + lookup("late.cassandra.test"));
        System.out.println("lookup never.cassandra.invalid: " + lookup("never.cassandra.invalid"));

        final int closedPort;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = probe.getLocalPort();
        }
        System.setProperty("closedPort", Integer.toString(closedPort));
        final ServerSocket tcp = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        System.setProperty("tcpPort", Integer.toString(tcp.getLocalPort()));
        final Thread acceptor = new Thread(() -> {
            while (true) {
                try {
                    final Socket s = tcp.accept();
                    TCP_ACCEPTED.incrementAndGet();
                    if ("driver".equals(args[0])) {
                        s.close();
                        continue;
                    }
                    final Thread reader = new Thread(() -> {
                        try (BufferedReader r = new BufferedReader(
                                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))) {
                            while (r.readLine() != null) {
                                TCP_LINES.incrementAndGet();
                            }
                        } catch (final IOException ignored) {
                            return;
                        }
                    });
                    reader.setDaemon(true);
                    reader.start();
                } catch (final IOException e) {
                    return;
                }
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();

        if ("driver".equals(args[0])) {
            driverProbe(tcp.getLocalPort());
        } else {
            configuration(args[0], Paths.get(args[1]));
        }

        System.out.println("main finished");
        final Thread exitWatch = new Thread(() -> {
            try {
                TimeUnit.SECONDS.sleep(8);
            } catch (final InterruptedException e) {
                return;
            }
            final TreeSet<String> alive = new TreeSet<>();
            for (final Thread t : Thread.getAllStackTraces().keySet()) {
                if (!t.isDaemon() && t.isAlive()) {
                    alive.add(t.getName().replaceAll("[0-9]+", "N"));
                }
            }
            System.out.println("JVM DID NOT EXIT within 8 s of main returning; non-daemon threads: " + alive);
            Runtime.getRuntime().halt(3);
        });
        exitWatch.setDaemon(true);
        exitWatch.start();
    }

    private static void configuration(final String configFile, final Path workDir) throws Exception {
        Files.createDirectories(workDir);
        appLog = workDir.resolve("app.log");
        Files.deleteIfExists(appLog);
        System.setProperty("workDir", workDir.toString());
        System.setProperty("log4j.configurationFile", configFile);

        System.out.println("--- status logger output of the first configuration ---");
        LoggerContext first = null;
        try {
            first = (LoggerContext) LogManager.getContext(false);
        } catch (final Throwable t) {
            System.out.println("LogManager.getContext THREW: " + oneLine(t));
            first = (LoggerContext) LogManager.getContext(false);
        }
        final LoggerContext ctx = first;
        System.out.println("--- end ---");
        report(ctx, "after the first configuration");
        final Logger log = LogManager.getLogger("repro");
        log(log, "before-dns", 5, 0);
        counts("5 events logged before the name exists");

        for (final String host : LATE_HOSTS) {
            NameTable.put(host, 127, 0, 0, 1);
        }
        System.out.println("=== name table changed: the late.* names -> 127.0.0.1 ===");
        System.out.println("lookup late.cassandra.test after: " + lookup("late.cassandra.test"));
        log(log, "after-dns", 20, 150);
        Thread.sleep(300);
        report(ctx, "3 s after the name exists, no reconfigure");
        counts("20 more events logged after the name exists");

        System.out.println("--- status logger output of reconfigure() ---");
        try {
            ctx.reconfigure();
        } catch (final Throwable t) {
            System.out.println("reconfigure() THREW: " + oneLine(t));
        }
        System.out.println("--- end ---");
        report(ctx, "after reconfigure()");
        log(LogManager.getLogger("repro"), "after-reconfigure", 5, 0);
        Thread.sleep(300);
        counts("5 more events logged after reconfigure()");
        ctx.stop();
    }

    private static void driverProbe(final int closedPort) {
        System.out.println("--- DataStax driver alone, InetSocketAddress.createUnresolved(late.cassandra.test) ---");
        System.out.println("the port is a loopback listener that counts TCP connections and closes them at once");
        final Cluster cluster = Cluster.builder()
                .addContactPointsWithPorts(InetSocketAddress.createUnresolved("late.cassandra.test", closedPort))
                .withClusterName("repro")
                .build();
        System.out.println("Cluster.build(): ok, nothing resolved or connected yet");
        connect(cluster, "connect() while the name does not exist");
        NameTable.put("late.cassandra.test", 127, 0, 0, 1);
        System.out.println("=== name table changed: late.cassandra.test -> 127.0.0.1 ===");
        System.out.println("lookup late.cassandra.test after: " + lookup("late.cassandra.test"));
        connect(cluster, "connect() on the same Cluster after the name exists");
        cluster.closeAsync().force();
        final Cluster second = Cluster.builder()
                .addContactPointsWithPorts(InetSocketAddress.createUnresolved("late.cassandra.test", closedPort))
                .withClusterName("repro")
                .build();
        connect(second, "connect() on a new Cluster after the name exists");
        second.closeAsync().force();
        System.out.println("--- DataStax driver alone, Cluster.Builder.addContactPoint(String) ---");
        try {
            Cluster.builder().addContactPoint("never.cassandra.invalid");
            System.out.println("addContactPoint(never.cassandra.invalid): accepted");
        } catch (final RuntimeException e) {
            System.out.println("addContactPoint(never.cassandra.invalid): " + oneLine(e));
        }
    }

    private static void connect(final Cluster cluster, final String label) {
        final long t0 = System.nanoTime();
        try {
            cluster.connect();
            System.out.println(label + ": connected");
        } catch (final RuntimeException e) {
            System.out.println(label + ": " + oneLine(e) + " (" + (System.nanoTime() - t0) / 1_000_000 + " ms)");
        }
        try {
            Thread.sleep(300);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        System.out.println("  TCP connections that reached the loopback listener so far: " + TCP_ACCEPTED.get());
    }

    private static String oneLine(final Throwable e) {
        String s = e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()).replace('\n', ' ');
        if (e.getCause() != null) {
            s += " <- " + e.getCause().getClass().getSimpleName() + ": "
                    + String.valueOf(e.getCause().getMessage()).replace('\n', ' ');
        }
        return s.length() > 330 ? s.substring(0, 330) + "…" : s;
    }

    private static String lookup(final String host) {
        try {
            return InetAddress.getByName(host).getHostAddress();
        } catch (final UnknownHostException e) {
            return "UnknownHostException";
        }
    }

    private static void log(final Logger log, final String prefix, final int count, final long pauseMillis)
            throws InterruptedException {
        for (int i = 1; i <= count; i++) {
            log.info(prefix + "-" + i);
            if (pauseMillis > 0) {
                Thread.sleep(pauseMillis);
            }
        }
    }

    private static void counts(final String label) throws IOException {
        final long fileLines = Files.exists(appLog) ? Files.readAllLines(appLog).size() : -1;
        System.out.println("  " + label + ": FILE lines total=" + fileLines + " · TCP lines received total="
                + TCP_LINES.get());
    }

    private static void report(final LoggerContext ctx, final String label) {
        final Configuration config = ctx.getConfiguration();
        System.out.println("=== " + label + " (" + config.getClass().getSimpleName() + ") ===");
        final Map<String, Appender> root = config.getRootLogger().getAppenders();
        for (final String name : NAMES) {
            final Appender a = config.getAppender(name);
            if (a == null) {
                System.out.println("  appender " + name + ": MISSING");
                continue;
            }
            String extra = " started=" + a.isStarted() + " attachedToRoot=" + root.containsKey(name);
            if (a instanceof AbstractDatabaseAppender) {
                extra += " manager.isRunning=" + ((AbstractDatabaseAppender<?>) a).getManager().isRunning();
            }
            System.out.println("  appender " + name + ": present" + extra);
        }
    }
}
