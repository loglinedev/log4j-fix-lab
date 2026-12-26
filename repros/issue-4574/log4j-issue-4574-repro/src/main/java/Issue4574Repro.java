import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.ConsoleAppender;
import org.apache.logging.log4j.core.appender.FileAppender;
import org.apache.logging.log4j.core.appender.OutputStreamAppender;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.apache.logging.log4j.core.appender.RollingRandomAccessFileAppender;
import org.apache.logging.log4j.core.appender.SocketAppender;
import org.apache.logging.log4j.core.appender.rolling.DefaultRolloverStrategy;
import org.apache.logging.log4j.core.appender.rolling.RollingFileManager;
import org.apache.logging.log4j.core.appender.rolling.SizeBasedTriggeringPolicy;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.config.builder.api.ConfigurationBuilder;
import org.apache.logging.log4j.core.config.builder.api.ConfigurationBuilderFactory;
import org.apache.logging.log4j.core.config.builder.impl.BuiltConfiguration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.core.net.Protocol;
import org.apache.logging.log4j.message.SimpleMessage;

public class Issue4574Repro {

    private static final long THRESHOLD = 64 * 1024;

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        final Path dir = Files.createTempDirectory("pr4576-" + scenario + "-");
        switch (scenario) {
            case "R1-RollingFile-control":
                reporterSteps(dir, "RollingFile", false);
                break;
            case "R1-RollingFile-failure":
                reporterSteps(dir, "RollingFile", true);
                break;
            case "R2-RollingRandomAccessFile-control":
                reporterSteps(dir, "RollingRandomAccessFile", false);
                break;
            case "R2-RollingRandomAccessFile-failure":
                reporterSteps(dir, "RollingRandomAccessFile", true);
                break;
            default:
                appendAfterStop(dir, scenario);
        }
    }

    private static void reporterSteps(final Path dir, final String type, final boolean failure) throws Exception {
        final Path active = dir.resolve("app.log");
        final Path archive = Files.createDirectory(dir.resolve("archive"));
        final byte[] prefill = new byte[(int) THRESHOLD - 100];
        Arrays.fill(prefill, (byte) 'p');
        Files.write(active, prefill);

        final ConfigurationBuilder<BuiltConfiguration> b = ConfigurationBuilderFactory.newConfigurationBuilder();
        b.setConfigurationName("pr4576");
        b.add(b.newAppender("R", type)
                .addAttribute("fileName", active.toString())
                .addAttribute("filePattern", archive.resolve("app-%i.log").toString())
                .add(b.newLayout("PatternLayout").addAttribute("pattern", "%m%n"))
                .addComponent(b.newComponent("Policies")
                        .addComponent(b.newComponent("SizeBasedTriggeringPolicy").addAttribute("size", "64 KB"))));
        b.add(b.newRootLogger(Level.INFO).add(b.newAppenderRef("R")));
        final LoggerContext ctx = Configurator.initialize(b.build());
        final Logger logger = LogManager.getLogger("repro");
        final Appender r = ctx.getConfiguration().getAppender("R");
        final RollingFileManager manager = r instanceof RollingFileAppender
                ? ((RollingFileAppender) r).getManager()
                : ((RollingRandomAccessFileAppender) r).getManager();

        final char[] big = new char[199];
        Arrays.fill(big, 'b');
        logger.info(new String(big));
        report("after crossing message", active, archive, manager);

        if (failure) {
            Files.setPosixFilePermissions(active, PosixFilePermissions.fromString("r--r--r--"));
            Files.setPosixFilePermissions(archive, PosixFilePermissions.fromString("r-xr-xr-x"));
        }
        logger.info("trigger");
        if (failure) {
            Files.setPosixFilePermissions(archive, PosixFilePermissions.fromString("rwxr-xr-x"));
            Files.setPosixFilePermissions(active, PosixFilePermissions.fromString("rw-r--r--"));
        }
        report("after trigger, access restored", active, archive, manager);

        for (int i = 0; i < 100; i++) {
            logger.info("marker-" + i);
        }
        report("after 100 markers", active, archive, manager);
        final String content = new String(Files.readAllBytes(active), StandardCharsets.US_ASCII);
        System.out.println("RESULT " + type + (failure ? " failure" : " control") + ": active contains marker-99="
                + content.contains("marker-99") + " active length=" + Files.size(active) + " manager size="
                + manager.getFileSize() + " archived files=" + archived(archive));
        Configurator.shutdown(ctx);
    }

    private static void report(final String step, final Path active, final Path archive, final RollingFileManager m)
            throws Exception {
        System.out.println("STEP " + step + ": active length=" + (Files.exists(active) ? Files.size(active) : -1)
                + " manager size=" + m.getFileSize() + " archived files=" + archived(archive));
    }

    private static int archived(final Path archive) {
        final String[] names = archive.toFile().list();
        return names == null ? -1 : names.length;
    }

    private static void appendAfterStop(final Path dir, final String scenario) throws Exception {
        final DefaultConfiguration cfg = new DefaultConfiguration();
        final PatternLayout layout =
                PatternLayout.newBuilder().withPattern("%m%n").withConfiguration(cfg).build();
        final Path file = dir.resolve("app.log");
        ServerSocket server = null;
        final Appender appender;
        switch (scenario) {
            case "S1-File":
                appender = FileAppender.newBuilder()
                        .setName("A")
                        .withFileName(file.toString())
                        .setLayout(layout)
                        .setIgnoreExceptions(false)
                        .setConfiguration(cfg)
                        .build();
                break;
            case "S2-RollingFile":
                appender = RollingFileAppender.newBuilder()
                        .setName("A")
                        .withFileName(file.toString())
                        .withFilePattern(dir.resolve("app-%i.log").toString())
                        .withPolicy(SizeBasedTriggeringPolicy.createPolicy("64 KB"))
                        .withStrategy(DefaultRolloverStrategy.newBuilder()
                                .withConfig(cfg)
                                .build())
                        .setLayout(layout)
                        .setIgnoreExceptions(false)
                        .setConfiguration(cfg)
                        .build();
                break;
            case "S3-RollingRandomAccessFile":
                appender = RollingRandomAccessFileAppender.newBuilder()
                        .setName("A")
                        .withFileName(file.toString())
                        .withFilePattern(dir.resolve("app-%i.log").toString())
                        .withPolicy(SizeBasedTriggeringPolicy.createPolicy("64 KB"))
                        .withStrategy(DefaultRolloverStrategy.newBuilder()
                                .withConfig(cfg)
                                .build())
                        .setLayout(layout)
                        .setIgnoreExceptions(false)
                        .setConfiguration(cfg)
                        .build();
                break;
            case "S4-OutputStream":
                appender = OutputStreamAppender.newBuilder()
                        .setName("A")
                        .setTarget(new FileOutputStream(file.toFile()))
                        .setLayout(layout)
                        .setIgnoreExceptions(false)
                        .build();
                break;
            case "S5-Console":
                appender = ConsoleAppender.newBuilder()
                        .setName("A")
                        .setLayout(layout)
                        .setIgnoreExceptions(false)
                        .setConfiguration(cfg)
                        .build();
                break;
            case "S6-SocketTcp":
                server = new ServerSocket(0);
                final ServerSocket s = server;
                final Thread reader = new Thread(() -> drain(s));
                reader.setDaemon(true);
                reader.start();
                appender = SocketAppender.newBuilder()
                        .setName("A")
                        .setHost("localhost")
                        .setPort(server.getLocalPort())
                        .setProtocol(Protocol.TCP)
                        .setLayout(layout)
                        .setIgnoreExceptions(false)
                        .setConfiguration(cfg)
                        .build();
                break;
            default:
                throw new IllegalArgumentException(scenario);
        }
        appender.start();
        appender.append(event("one"));
        appender.stop();
        if (Files.exists(file) && !scenario.equals("S4-OutputStream")) {
            Files.delete(file);
        }
        String outcome;
        try {
            appender.append(event("two"));
            outcome = "no exception";
        } catch (final RuntimeException e) {
            outcome = e.getClass().getSimpleName() + ": " + e.getMessage()
                    + (e.getCause() != null ? " / cause " + e.getCause() : "");
        }
        System.out.flush();
        System.out.println("RESULT " + scenario + ": append after stop -> " + outcome);
        if (!scenario.startsWith("S5") && !scenario.startsWith("S6")) {
            System.out.println("RESULT " + scenario + ": file exists after stop+delete+append="
                    + Files.exists(file) + " content=" + (Files.exists(file) ? quoted(file) : "-")
                    + " open handles on file=" + openHandles(file));
        }
        if (server != null) {
            server.close();
        }
    }

    private static String quoted(final Path file) throws Exception {
        return "'" + new String(Files.readAllBytes(file), StandardCharsets.US_ASCII).replace("\n", "\\n") + "'";
    }

    private static void drain(final ServerSocket server) {
        try (Socket socket = server.accept();
                InputStream in = socket.getInputStream()) {
            final byte[] buf = new byte[1024];
            while (in.read(buf) >= 0) {}
        } catch (final Exception ignored) {
        }
    }

    private static LogEvent event(final String text) {
        return Log4jLogEvent.newBuilder()
                .setLoggerName("repro")
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage(text))
                .build();
    }

    private static long openHandles(final Path file) throws Exception {
        final String pid = String.valueOf(ProcessHandle.current().pid());
        final Process p = new ProcessBuilder("lsof", "-p", pid, "-Fn").redirectErrorStream(true).start();
        final String target = file.toFile().getCanonicalPath();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            return r.lines().filter(l -> l.startsWith("n") && new File(l.substring(1)).getPath().endsWith(target.substring(target.indexOf("/pr4576-"))))
                    .count();
        }
    }
}
