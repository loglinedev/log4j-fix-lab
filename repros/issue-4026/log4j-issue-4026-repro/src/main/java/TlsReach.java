import java.io.FileInputStream;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

public class TlsReach {

    static final String TOKEN = "EVENT-";
    static final AtomicInteger received = new AtomicInteger();
    static final AtomicInteger connections = new AtomicInteger();
    static final AtomicBoolean stopping = new AtomicBoolean();
    static final List<Thread> readers = new ArrayList<>();

    public static void main(final String[] args) throws Exception {
        final String setting = args[0];
        final String configDir = args[1];
        final String serverKeyStore = args[2];
        final String trustStore = args[3];
        final int events = Integer.parseInt(args[4]);

        final boolean plain = setting.equals("reporter-tcp");
        final ServerSocket server = plain ? new ServerSocket(0) : tlsServer(serverKeyStore);
        server.setSoTimeout(1000);
        final Thread acceptor = new Thread(() -> accept(server), "receiver");
        acceptor.start();

        System.setProperty("logging.syslog.host", "localhost");
        System.setProperty("logging.syslog.port", Integer.toString(server.getLocalPort()));
        System.setProperty("repro.truststore", trustStore);

        final String config;
        boolean reporterFlow = false;
        boolean jvmTrustStore = false;
        boolean log4jProperties = false;
        switch (setting) {
            case "reporter-unchanged":
                config = "reporter-minimal-config.xml";
                reporterFlow = true;
                jvmTrustStore = true;
                break;
            case "reporter-with-root":
            case "reporter-tcp":
                config = "reporter-with-root.xml";
                reporterFlow = true;
                jvmTrustStore = true;
                break;
            case "syslog-protocol-ssl-jvm-truststore":
                config = "syslog-protocol-ssl.xml";
                jvmTrustStore = true;
                break;
            case "syslog-protocol-ssl-log4j-properties":
                config = "syslog-protocol-ssl.xml";
                log4jProperties = true;
                break;
            case "syslog-ssl-truststore":
                config = "syslog-ssl-truststore.xml";
                break;
            case "syslog-ssl-truststore-no-protocol":
                config = "syslog-ssl-truststore-no-protocol.xml";
                break;
            case "syslog-ssl-empty-jvm-truststore":
                config = "syslog-ssl-empty.xml";
                jvmTrustStore = true;
                break;
            case "socket-protocol-ssl-jvm-truststore":
                config = "socket-protocol-ssl.xml";
                jvmTrustStore = true;
                break;
            case "socket-protocol-ssl-log4j-properties":
                config = "socket-protocol-ssl.xml";
                log4jProperties = true;
                break;
            case "socket-ssl-truststore":
                config = "socket-ssl-truststore.xml";
                break;
            default:
                throw new IllegalArgumentException(setting);
        }
        System.setProperty("log4j2.configurationFile", configDir + "/" + config);
        if (log4jProperties) {
            System.setProperty("log4j2.trustStoreLocation", trustStore);
            System.setProperty("log4j2.trustStorePassword", "changeit");
            System.setProperty("log4j2.trustStoreType", "PKCS12");
        }

        final long start = System.nanoTime();
        int thrown = 0;
        String firstThrown = "";
        org.apache.logging.log4j.Logger logger;
        if (reporterFlow) {
            org.apache.logging.log4j.LogManager.getRootLogger();
            System.setProperty("javax.net.ssl.trustStore", trustStore);
            System.setProperty("javax.net.ssl.trustStorePassword", "changeit");
            System.setProperty("logging.level", "INFO");
            System.setProperty("logging.syslog.enabled", "true");
            System.setProperty("logging.syslog.protocol", plain ? "TCP" : "SSL");
            org.apache.logging.log4j.core.config.Configurator.reconfigure();
            logger = org.apache.logging.log4j.LogManager.getRootLogger();
        } else {
            if (jvmTrustStore) {
                System.setProperty("javax.net.ssl.trustStore", trustStore);
                System.setProperty("javax.net.ssl.trustStorePassword", "changeit");
            }
            logger = org.apache.logging.log4j.LogManager.getLogger("app");
        }
        final Object appenders = ((org.apache.logging.log4j.core.LoggerContext)
                        org.apache.logging.log4j.LogManager.getContext(false))
                .getConfiguration()
                .getAppenders()
                .keySet();
        for (int i = 0; i < events; i++) {
            try {
                logger.info(TOKEN + String.format("%06d", i));
            } catch (final Throwable t) {
                thrown++;
                if (firstThrown.isEmpty()) {
                    firstThrown = t.toString();
                }
            }
        }
        org.apache.logging.log4j.LogManager.shutdown();
        final long millis = (System.nanoTime() - start) / 1_000_000;

        stopping.set(true);
        acceptor.join(10_000);
        synchronized (readers) {
            for (final Thread reader : readers) {
                reader.join(10_000);
            }
        }
        server.close();
        System.out.println("RESULT setting=" + setting + " config=" + config + " appenders=" + appenders
                + " sent=" + events + " received=" + received.get() + " connections=" + connections.get()
                + " thrownToCaller=" + thrown + (firstThrown.isEmpty() ? "" : " firstThrown=" + firstThrown)
                + " millis=" + millis);
        System.exit(0);
    }

    static ServerSocket tlsServer(final String keyStorePath) throws Exception {
        final KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(keyStorePath)) {
            keyStore.load(in, "changeit".toCharArray());
        }
        final KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        factory.init(keyStore, "changeit".toCharArray());
        final SSLContext context = SSLContext.getInstance("TLS");
        context.init(factory.getKeyManagers(), null, null);
        return context.getServerSocketFactory().createServerSocket(0);
    }

    static void accept(final ServerSocket server) {
        while (true) {
            try {
                final Socket socket = server.accept();
                connections.incrementAndGet();
                final Thread reader = new Thread(() -> read(socket), "receiver-connection");
                synchronized (readers) {
                    readers.add(reader);
                }
                reader.start();
            } catch (final SocketTimeoutException e) {
                if (stopping.get()) {
                    return;
                }
            } catch (final Exception e) {
                return;
            }
        }
    }

    static void read(final Socket socket) {
        final StringBuilder tail = new StringBuilder();
        final byte[] buffer = new byte[8192];
        try (InputStream in = socket.getInputStream()) {
            int n;
            while ((n = in.read(buffer)) > 0) {
                tail.append(new String(buffer, 0, n, StandardCharsets.ISO_8859_1));
                int at;
                int from = 0;
                while ((at = tail.indexOf(TOKEN, from)) >= 0 && at + TOKEN.length() + 6 <= tail.length()) {
                    received.incrementAndGet();
                    from = at + TOKEN.length();
                }
                tail.delete(0, Math.max(from, tail.length() - (TOKEN.length() + 6)));
            }
        } catch (final Exception e) {
            System.out.println("RECEIVER " + e);
        }
    }
}
