import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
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
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.layout.template.json.util.JsonReader;
import org.apache.logging.log4j.message.StructuredDataMessage;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

/**
 * One case per JVM: {@code UdpCase <case> <output directory>}.
 * Every datagram goes to a receiver bound on 127.0.0.1 with an ephemeral port; nothing leaves the machine.
 */
public class UdpCase {

    private static final List<String> STATUS = new ArrayList<>();

    public static void main(final String[] args) throws Exception {
        final String name = args[0];
        final Path out = Paths.get(args[1]);
        Files.createDirectories(out);
        try (DatagramSocket rx = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
                DatagramSocket probe = new DatagramSocket()) {
            rx.setReceiveBufferSize(1 << 20);
            rx.setSoTimeout(1500);
            System.setProperty("udp.port", Integer.toString(rx.getLocalPort()));
            System.setProperty("out.dir", out.toString());
            if (!name.equals("status-default")) StatusLogger.getLogger().registerListener(new StatusListener() {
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
            System.out.printf(
                    "case %s: receiver 127.0.0.1:%d rcvbuf=%d, JDK default sndbuf=%d%n",
                    name, rx.getLocalPort(), rx.getReceiveBufferSize(), probe.getSendBufferSize());
            final Logger logger = LogManager.getLogger("repro.Udp");
            final int sent = send(name, logger);
            logger.info("small-after");
            for (int i = 0; i <= sent; i++) {
                final DatagramPacket p = new DatagramPacket(new byte[70_000], 70_000);
                try {
                    rx.receive(p);
                } catch (final SocketTimeoutException e) {
                    System.out.printf("  datagram %d: none received%n", i);
                    continue;
                }
                final byte[] bytes = Arrays.copyOf(p.getData(), p.getLength());
                Files.write(out.resolve(name + "-" + i + ".bin"), bytes);
                System.out.printf(
                        "  datagram %d: %d bytes | utf-8 %s | last bytes %s | %s%n",
                        i, bytes.length, utf8(bytes), tailHex(bytes), verdict(name, bytes));
            }
            ((LoggerContext) LogManager.getContext(false)).stop();
            if (name.equals("failover")) {
                final Path fallback = out.resolve("failover-fallback.log");
                final List<String> lines = Files.exists(fallback)
                        ? Files.readAllLines(fallback, StandardCharsets.UTF_8)
                        : new ArrayList<String>();
                final StringBuilder sizes = new StringBuilder();
                for (final String line : lines) {
                    sizes.append(line.length()).append(' ');
                }
                System.out.printf("  failover file: %d event(s), lengths %s%n", lines.size(), sizes.toString().trim());
            }
            synchronized (STATUS) {
                if (name.equals("status-default")) {
                    System.out.println("  no listener registered, no status attribute: any line above from the default status console is all the user sees");
                } else if (STATUS.isEmpty()) {
                    System.out.println("  status logger (WARN and above): nothing");
                }
                for (final String s : STATUS) {
                    System.out.println("  status: " + s.substring(0, Math.min(170, s.length())).replace('\n', ' '));
                }
            }
        }
    }

    private static int send(final String name, final Logger logger) {
        switch (name) {
            case "syslog-mid":
                logger.info("MID-START " + repeat("x", 20_000) + " MID-END");
                return 1;
            case "failover":
            case "status-default":
            case "syslog-ascii":
                logger.info("BIG-START " + repeat("x", 80_000) + " BIG-END");
                return 1;
            case "syslog-utf8":
                logger.info(repeat("€", 30_000));
                logger.info("a" + repeat("€", 30_000));
                logger.info("ab" + repeat("€", 30_000));
                return 3;
            case "syslog-sd": {
                ThreadContext.put("requestId", "r-1");
                final StructuredDataMessage msg = new StructuredDataMessage("login", "login ok", "audit");
                msg.put("a_user", "alice");
                msg.put("b_note", repeat("\"", 70_000));
                msg.put("z_ip", "10.0.0.1");
                logger.info(msg);
                ThreadContext.clearMap();
                return 1;
            }
            case "syslog-sd-escape": {
                final StructuredDataMessage msg = new StructuredDataMessage("login", "login ok", "audit");
                msg.put("b_note", "p" + repeat("\"", 70_000));
                msg.put("z_ip", "10.0.0.1");
                logger.info(msg);
                return 1;
            }
            case "gelf-off":
            case "jtl-ecs":
            case "jtl-ecs-unbounded":
                ThreadContext.put("user", "alice");
                logger.info("BIG-START \"quoted\" " + repeat("x", 80_000) + " BIG-END");
                ThreadContext.clearMap();
                return 1;
            case "jtl-ecs-maxlen":
            case "gelf-gzip-compressible":
                logger.info("BIG-START " + repeat("x", 80_000) + " BIG-END");
                return 1;
            case "gelf-gzip": {
                final Random random = new Random(4517);
                final StringBuilder sb = new StringBuilder(120_000);
                final String alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
                for (int i = 0; i < 120_000; i++) {
                    sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                logger.info(sb.toString());
                return 1;
            }
            default:
                throw new IllegalArgumentException(name);
        }
    }

    private static String repeat(final String s, final int n) {
        final StringBuilder sb = new StringBuilder(s.length() * n);
        for (int i = 0; i < n; i++) {
            sb.append(s);
        }
        return sb.toString();
    }

    private static String utf8(final byte[] bytes) {
        try {
            StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return "valid";
        } catch (final CharacterCodingException e) {
            return "INVALID (" + e.getMessage() + ")";
        }
    }

    private static String tailHex(final byte[] bytes) {
        final StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, bytes.length - 6); i < bytes.length; i++) {
            sb.append(String.format("%02x", bytes[i]));
        }
        return sb.toString();
    }

    private static String verdict(final String name, final byte[] bytes) {
        if (name.startsWith("syslog") || name.equals("failover") || name.equals("status-default")) {
            return rfc5424(new String(bytes, StandardCharsets.UTF_8));
        }
        if (name.startsWith("gelf-gzip")) {
            if (bytes.length < 2 || (bytes[0] & 0xff) != 0x1f || (bytes[1] & 0xff) != 0x8b) {
                return "not GZIP: " + json(new String(bytes, StandardCharsets.UTF_8));
            }
            final ByteArrayOutputStream plain = new ByteArrayOutputStream();
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                final byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    plain.write(buffer, 0, n);
                }
            } catch (final IOException e) {
                return "GZIP: FAILS after " + plain.size() + " inflated bytes (" + e + ")";
            }
            return "GZIP: ok, " + plain.size() + " bytes inflated, "
                    + json(new String(plain.toByteArray(), StandardCharsets.UTF_8));
        }
        return json(new String(bytes, StandardCharsets.UTF_8));
    }

    private static String json(final String text) {
        final String trimmed = text.endsWith("\0") ? text.substring(0, text.length() - 1) : text;
        try {
            final Object value = JsonReader.read(trimmed.trim());
            if (value instanceof java.util.Map) {
                return "JSON: parses, keys " + ((java.util.Map<?, ?>) value).keySet();
            }
            return "JSON: parses";
        } catch (final RuntimeException e) {
            final String m = String.valueOf(e.getMessage());
            return "JSON: DOES NOT PARSE (" + m.substring(0, Math.min(90, m.length())) + ")";
        }
    }

    /**
     * Walks the STRUCTURED-DATA field of an RFC 5424 message (six header fields, then SD-ELEMENTs or "-").
     */
    private static String rfc5424(final String s) {
        int pos = 0;
        for (int field = 0; field < 6; field++) {
            pos = s.indexOf(' ', pos) + 1;
            if (pos == 0) {
                return "RFC 5424: header incomplete";
            }
        }
        if (pos >= s.length()) {
            return "RFC 5424: no STRUCTURED-DATA";
        }
        if (s.charAt(pos) == '-') {
            return "RFC 5424: SD '-', MSG " + (s.length() - pos - 2) + " chars";
        }
        int elements = 0;
        final List<String> ids = new ArrayList<>();
        while (pos < s.length() && s.charAt(pos) == '[') {
            int i = pos + 1;
            final int idEnd = indexOfAny(s, i);
            ids.add(s.substring(i, Math.min(idEnd, i + 40)));
            boolean inValue = false;
            boolean closed = false;
            for (; i < s.length(); i++) {
                final char c = s.charAt(i);
                if (inValue) {
                    if (c == '\\') {
                        if (i + 1 >= s.length()) {
                            return "RFC 5424: SD NOT CLOSED, ends on a lone '\\' inside a PARAM-VALUE; elements " + ids;
                        }
                        i++;
                    } else if (c == '"') {
                        inValue = false;
                    }
                } else if (c == '"') {
                    inValue = true;
                } else if (c == ']') {
                    closed = true;
                    break;
                }
            }
            if (!closed) {
                return "RFC 5424: SD NOT CLOSED, ends inside " + (inValue ? "a PARAM-VALUE" : "an SD-ELEMENT")
                        + "; elements " + ids;
            }
            elements++;
            pos = i + 1;
        }
        return "RFC 5424: SD closed, " + elements + " element(s) " + ids + ", MSG " + Math.max(0, s.length() - pos - 1)
                + " chars";
    }

    private static int indexOfAny(final String s, final int from) {
        for (int i = from; i < s.length(); i++) {
            final char c = s.charAt(i);
            if (c == ' ' || c == ']') {
                return i;
            }
        }
        return s.length();
    }
}
