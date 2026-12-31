import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.security.KeyStore;
import java.util.TreeSet;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;

public class ReachRepro {

    private static final ByteArrayOutputStream RECEIVED = new ByteArrayOutputStream();

    private static synchronized void received(final byte[] bytes, final int length) {
        RECEIVED.write(bytes, 0, length);
    }

    private static synchronized String receivedText() {
        return new String(RECEIVED.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private static void acceptLoop(final ServerSocket server) {
        final Thread acceptor = new Thread(() -> {
            while (true) {
                try {
                    final Socket socket = server.accept();
                    final Thread reader = new Thread(() -> {
                        final byte[] buffer = new byte[8192];
                        try (InputStream in = socket.getInputStream()) {
                            int n;
                            while ((n = in.read(buffer)) > 0) {
                                received(buffer, n);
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
    }

    private static int count(final String text, final String prefix, final int events) {
        int found = 0;
        for (int i = 1; i <= events; i++) {
            if (text.contains(prefix + i + ";")) {
                found++;
            }
        }
        return found;
    }

    public static void main(final String[] args) throws Exception {
        final String dns = System.getProperty("repro.dns", "late");
        final boolean touch = Boolean.getBoolean("repro.touch");
        final boolean reconfigure = Boolean.getBoolean("repro.reconfigure");
        final int before = Integer.getInteger("repro.before", 5);
        final int after = Integer.getInteger("repro.after", 30);
        final long gapMillis = Long.getLong("repro.gapMillis", 100L);
        final Path hosts = Paths.get(System.getProperty("jdk.net.hosts.file"));
        final Path config = Paths.get(System.getProperty("log4j.configurationFile"));
        final Path fallback = Paths.get(System.getProperty("repro.fallbackFile"));
        final String unpublished = "127.0.0.1 localhost\n";
        final String published = "127.0.0.1 localhost\n127.0.0.1 collector.test\n";
        Files.write(hosts, ("early".equals(dns) ? published : unpublished).getBytes(StandardCharsets.US_ASCII));

        final ServerSocket tcp = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        acceptLoop(tcp);
        final KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(System.getProperty("repro.keyStore"))) {
            keyStore.load(in, "changeit".toCharArray());
        }
        final KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(keyStore, "changeit".toCharArray());
        final SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keys.getKeyManagers(), null, null);
        final ServerSocket ssl =
                sslContext.getServerSocketFactory().createServerSocket(0, 50, InetAddress.getLoopbackAddress());
        acceptLoop(ssl);
        final DatagramSocket udp = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        final Thread udpReader = new Thread(() -> {
            final byte[] buffer = new byte[65535];
            while (true) {
                try {
                    final DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    udp.receive(packet);
                    received(buffer, packet.getLength());
                } catch (final IOException e) {
                    return;
                }
            }
        });
        udpReader.setDaemon(true);
        udpReader.start();
        System.setProperty("tcpPort", Integer.toString(tcp.getLocalPort()));
        System.setProperty("sslPort", Integer.toString(ssl.getLocalPort()));
        System.setProperty("udpPort", Integer.toString(udp.getLocalPort()));

        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        System.out.println("appenders at start: " + new TreeSet<>(context.getConfiguration().getAppenders().keySet()));
        final Logger logger = LogManager.getLogger("app");
        for (int i = 1; i <= before; i++) {
            logger.info("before-dns-" + i + ";");
            Thread.sleep(gapMillis);
        }
        Files.write(hosts, published.getBytes(StandardCharsets.US_ASCII));
        if (touch) {
            Files.setLastModifiedTime(config, FileTime.fromMillis(System.currentTimeMillis()));
        }
        if (reconfigure) {
            context.reconfigure();
        }
        for (int i = 1; i <= after; i++) {
            logger.info("after-dns-" + i + ";");
            Thread.sleep(gapMillis);
        }
        System.out.println("appenders at end: " + new TreeSet<>(context.getConfiguration().getAppenders().keySet()));
        LogManager.shutdown();
        int size = -1;
        while (size != receivedText().length()) {
            size = receivedText().length();
            Thread.sleep(300);
        }
        final String text = receivedText();
        final String file = Files.exists(fallback)
                ? new String(Files.readAllBytes(fallback), StandardCharsets.ISO_8859_1)
                : "";
        final int collectorAfter = count(text, "after-dns-", after);
        final String result = "collector received before DNS: " + count(text, "before-dns-", before) + " of " + before
                + "\ncollector received after DNS: " + collectorAfter + " of " + after
                + "\nfallback file before DNS: " + count(file, "before-dns-", before) + " of " + before
                + "\nfallback file after DNS: " + count(file, "after-dns-", after) + " of " + after
                + "\nRESULT " + (collectorAfter == after ? "ALL" : collectorAfter == 0 ? "NONE" : "PART") + " "
                + collectorAfter + "/" + after + "\n";
        System.out.print(result);
        Files.write(Paths.get(System.getProperty("repro.resultFile")), result.getBytes(StandardCharsets.US_ASCII));
    }
}
