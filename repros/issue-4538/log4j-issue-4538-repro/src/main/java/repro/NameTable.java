package repro;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class NameTable {

    private static final Map<String, byte[]> NAMES = new ConcurrentHashMap<>();

    static {
        NAMES.put("localhost", new byte[] {127, 0, 0, 1});
    }

    private NameTable() {}

    public static void put(final String name, final int... octets) {
        final byte[] bytes = new byte[octets.length];
        for (int i = 0; i < octets.length; i++) {
            bytes[i] = (byte) octets[i];
        }
        NAMES.put(name.toLowerCase(), bytes);
        writeHostsFile();
    }

    public static InetAddress[] lookup(final String name) throws UnknownHostException {
        final byte[] bytes = NAMES.get(name.toLowerCase());
        if (bytes == null) {
            throw new UnknownHostException(name + ": not in the repro name table");
        }
        return new InetAddress[] {InetAddress.getByAddress(name, bytes)};
    }

    public static String reverse(final byte[] address) throws UnknownHostException {
        for (final Map.Entry<String, byte[]> entry : NAMES.entrySet()) {
            if (java.util.Arrays.equals(entry.getValue(), address)) {
                return entry.getKey();
            }
        }
        throw new UnknownHostException("no name for address in the repro name table");
    }

    public static void writeHostsFile() {
        final String file = System.getProperty("jdk.net.hosts.file");
        if (file == null) {
            return;
        }
        final StringBuilder sb = new StringBuilder();
        for (final Map.Entry<String, byte[]> entry : NAMES.entrySet()) {
            final byte[] b = entry.getValue();
            sb.append(b[0] & 0xff).append('.').append(b[1] & 0xff).append('.').append(b[2] & 0xff).append('.')
                    .append(b[3] & 0xff).append(' ').append(entry.getKey()).append('\n');
        }
        try {
            Files.write(Paths.get(file), sb.toString().getBytes(StandardCharsets.US_ASCII));
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
