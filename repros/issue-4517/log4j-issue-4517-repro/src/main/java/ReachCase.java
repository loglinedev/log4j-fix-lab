import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.GZIPInputStream;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

/**
 * One run per JVM: {@code ReachCase <case> <tcp|udp> <message characters> <random|plain> <output directory> <run>}.
 * The appender comes from the configuration file named by {@code log4j2.configurationFile}; the program logs one
 * large event and one small event through the Log4j API and prints what a receiver on 127.0.0.1 got.
 */
public class ReachCase {

    private static final List<String> STATUS = new ArrayList<>();

    public static void main(final String[] args) throws Exception {
        final String name = args[0];
        final boolean tcp = args[1].equals("tcp");
        final int chars = Integer.parseInt(args[2]);
        final boolean random = args[3].equals("random");
        final Path out = Paths.get(args[4]);
        final String run = args[5];
        Files.createDirectories(out);
        final String fallbackName = name + "-fallback-" + run + ".log";
        System.setProperty("out.dir", out.toString());
        System.setProperty("fallback.name", fallbackName);
        StatusLogger.getLogger().registerListener(new StatusListener() {
            @Override
            public void log(final StatusData data) {
                synchronized (STATUS) {
                    STATUS.add(data.getLevel() + " " + data.getMessage().getFormattedMessage());
                }
            }

            @Override
            public Level getStatusLevel() {
                return Level.WARN;
            }

            @Override
            public void close() {}
        });
        final String big = "BIG-START " + body(chars, random) + " BIG-END";
        final StringBuilder line = new StringBuilder("run " + run + ": ");
        if (tcp) {
            try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                System.setProperty("rx.port", Integer.toString(server.getLocalPort()));
                final ByteArrayOutputStream received = new ByteArrayOutputStream();
                final Thread reader = new Thread(() -> {
                    try (Socket socket = server.accept();
                            InputStream in = socket.getInputStream()) {
                        final byte[] buffer = new byte[8192];
                        int n;
                        while ((n = in.read(buffer)) > 0) {
                            synchronized (received) {
                                received.write(buffer, 0, n);
                            }
                        }
                    } catch (final IOException e) {
                        System.out.println("  receiver: " + e);
                    }
                });
                reader.start();
                line.append(log(big));
                line.append(stop());
                reader.join(5000);
                final String text;
                synchronized (received) {
                    text = new String(received.toByteArray(), StandardCharsets.UTF_8);
                }
                line.append("stream ").append(text.length()).append(" chars, ").append(marks(text));
            }
        } else {
            try (DatagramSocket rx = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"))) {
                rx.setReceiveBufferSize(1 << 20);
                rx.setSoTimeout(1000);
                System.setProperty("rx.port", Integer.toString(rx.getLocalPort()));
                line.append(log(big));
                final List<String> datagrams = new ArrayList<>();
                drain(rx, datagrams);
                final String stopped = stop();
                drain(rx, datagrams);
                line.append(stopped).append("datagrams ").append(datagrams);
            }
        }
        final Path fallback = out.resolve(fallbackName);
        if (Files.exists(fallback)) {
            final StringBuilder sizes = new StringBuilder();
            for (final String l : Files.readAllLines(fallback, StandardCharsets.UTF_8)) {
                sizes.append(l.length()).append(' ');
            }
            line.append(" | fallback file line lengths [").append(sizes.toString().trim()).append(']');
            Files.delete(fallback);
        }
        synchronized (STATUS) {
            line.append(" | status WARN+ ").append(STATUS.size());
            for (final String s : STATUS) {
                line.append(" {").append(s, 0, Math.min(110, s.length())).append('}');
            }
        }
        System.out.println(line.toString().replace('\n', ' '));
    }

    private static void drain(final DatagramSocket rx, final List<String> datagrams) throws IOException {
        for (int i = 0; i < 3; i++) {
            final DatagramPacket p = new DatagramPacket(new byte[70_000], 70_000);
            try {
                rx.receive(p);
            } catch (final SocketTimeoutException e) {
                return;
            }
            final byte[] bytes = Arrays.copyOf(p.getData(), p.getLength());
            datagrams.add(bytes.length + " bytes (" + marks(decode(bytes)) + ")");
        }
    }

    private static String stop() {
        try {
            ((LoggerContext) LogManager.getContext(false)).stop();
            return "";
        } catch (final RuntimeException e) {
            return "context stop threw " + e.getClass().getSimpleName() + " | ";
        }
    }

    private static String log(final String big) {
        final Logger logger = LogManager.getLogger("repro.Reach");
        final StringBuilder thrown = new StringBuilder();
        try {
            logger.info(big);
        } catch (final RuntimeException e) {
            thrown.append("big event threw ").append(e.getClass().getSimpleName()).append(" | ");
        }
        try {
            logger.info("small-after");
        } catch (final RuntimeException e) {
            thrown.append("small event threw ").append(e.getClass().getSimpleName()).append(" | ");
        }
        return thrown.toString();
    }

    private static String body(final int chars, final boolean random) {
        final StringBuilder sb = new StringBuilder(chars);
        final Random source = new Random(4517);
        final String alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        for (int i = 0; i < chars; i++) {
            sb.append(random ? alphabet.charAt(source.nextInt(alphabet.length())) : 'x');
        }
        return sb.toString();
    }

    private static String decode(final byte[] bytes) {
        if (bytes.length > 2 && (bytes[0] & 0xff) == 0x1f && (bytes[1] & 0xff) == 0x8b) {
            final ByteArrayOutputStream plain = new ByteArrayOutputStream();
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                final byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    plain.write(buffer, 0, n);
                }
            } catch (final IOException e) {
                return "GZIP-FAILS " + new String(plain.toByteArray(), StandardCharsets.UTF_8);
            }
            return "GZIP-OK " + new String(plain.toByteArray(), StandardCharsets.UTF_8);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static String marks(final String text) {
        final List<String> marks = new ArrayList<>();
        if (text.startsWith("GZIP-OK")) {
            marks.add("gzip ok");
        }
        if (text.startsWith("GZIP-FAILS")) {
            marks.add("gzip fails");
        }
        if (text.contains("BIG-START")) {
            marks.add("BIG-START");
        }
        if (text.contains("BIG-END")) {
            marks.add("BIG-END");
        }
        if (text.contains("small-after")) {
            marks.add("small-after");
        }
        return String.join(" ", marks);
    }
}
