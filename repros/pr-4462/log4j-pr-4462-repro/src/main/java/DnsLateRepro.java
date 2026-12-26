import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractOutputStreamAppender;

public class DnsLateRepro {
    public static void main(String[] args) throws Exception {
        Path hosts = Paths.get(System.getProperty("jdk.net.hosts.file"));
        Files.write(hosts, "127.0.0.1 localhost\n".getBytes(StandardCharsets.US_ASCII));
        ServerSocket tcp = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        DatagramSocket udp = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        System.setProperty("tcpPort", Integer.toString(tcp.getLocalPort()));
        System.setProperty("udpPort", Integer.toString(udp.getLocalPort()));
        AtomicInteger tcpLines = new AtomicInteger(), udpPackets = new AtomicInteger();
        Thread t = new Thread(() -> {
            try (Socket s = tcp.accept(); BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))) {
                while (r.readLine() != null) tcpLines.incrementAndGet();
            } catch (IOException ignored) {
            }
        });
        t.setDaemon(true);
        t.start();
        Thread u = new Thread(() -> {
            byte[] b = new byte[65535];
            while (true) {
                try {
                    udp.receive(new DatagramPacket(b, b.length));
                    udpPackets.incrementAndGet();
                } catch (IOException e) {
                    return;
                }
            }
        });
        u.setDaemon(true);
        u.start();

        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        for (String n : new String[] {"TCP", "UDP", "UDP_LOCALHOST"}) {
            Appender a = ctx.getConfiguration().getAppender(n);
            String extra = a instanceof AbstractOutputStreamAppender
                    ? " address=" + ((AbstractOutputStreamAppender<?>) a).getManager().getContentFormat().get("address")
                    : "";
            System.out.println("appender " + n + ": " + (a == null ? "MISSING" : "present") + extra);
        }
        Logger log = LogManager.getLogger("repro");
        long t0 = System.nanoTime();
        log.info("before-dns-1");
        System.out.println("first log call took " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        for (int i = 2; i <= 5; i++) log.info("before-dns-" + i);
        System.out.println("before DNS: tcp lines=" + tcpLines.get() + " udp packets=" + udpPackets.get());

        Files.write(hosts, "127.0.0.1 localhost\n127.0.0.1 collector.test\n".getBytes(StandardCharsets.US_ASCII));
        for (int i = 1; i <= 40; i++) {
            log.info("after-dns-" + i);
            Thread.sleep(100);
        }
        Thread.sleep(500);
        System.out.println("after DNS (40 events): tcp lines=" + tcpLines.get() + " udp packets=" + udpPackets.get());
        Appender a = ctx.getConfiguration().getAppender("TCP");
        if (a instanceof AbstractOutputStreamAppender) {
            System.out.println("TCP address after reconnect=" + ((AbstractOutputStreamAppender<?>) a).getManager().getContentFormat().get("address"));
        }
        ctx.stop();
    }
}
