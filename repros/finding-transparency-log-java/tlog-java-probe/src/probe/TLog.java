package probe;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

public final class TLog {

    private static final byte[] X509_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");
    private static final int TILE_WIDTH = 256;

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "vectors" -> vectors();
            case "write" -> write(Path.of(args[1]), Integer.parseInt(args[2]), args[3]);
            case "append" -> append(Path.of(args[1]), Integer.parseInt(args[2]));
            case "forge" -> forge(Path.of(args[1]), Integer.parseInt(args[2]), Integer.parseInt(args[3]));
            case "verify" -> verify(Path.of(args[1]), args.length > 2 ? Path.of(args[2]) : null);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    static byte[] sha256(byte[]... parts) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (byte[] p : parts) {
            md.update(p);
        }
        return md.digest();
    }

    static byte[] leafHash(byte[] entry) throws Exception {
        return sha256(new byte[] {0}, entry);
    }

    static byte[] nodeHash(byte[] left, byte[] right) throws Exception {
        return sha256(new byte[] {1}, left, right);
    }

    static byte[] root(List<byte[]> leafHashes, int from, int to) throws Exception {
        int n = to - from;
        if (n == 0) {
            return sha256();
        }
        if (n == 1) {
            return leafHashes.get(from);
        }
        int k = Integer.highestOneBit(n - 1);
        return nodeHash(root(leafHashes, from, from + k), root(leafHashes, from + k, to));
    }

    static String tilePath(String kind, long n, int width) {
        StringBuilder sb = new StringBuilder();
        String last = String.format("%03d", n % 1000);
        long rest = n / 1000;
        while (rest > 0) {
            sb.insert(0, String.format("x%03d/", rest % 1000));
            rest /= 1000;
        }
        sb.insert(0, "tile/" + kind + "/").append(last);
        if (width < TILE_WIDTH) {
            sb.append(".p/").append(width);
        }
        return sb.toString();
    }

    static byte[] rawPublicKey(PublicKey key) {
        byte[] enc = key.getEncoded();
        return Arrays.copyOfRange(enc, enc.length - 32, enc.length);
    }

    static PublicKey publicKey(byte[] raw) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(X509_PREFIX);
        out.write(raw);
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(out.toByteArray()));
    }

    static byte[] keyId(String name, byte[] rawPublic) throws Exception {
        return Arrays.copyOf(sha256(name.getBytes(StandardCharsets.UTF_8), new byte[] {0x0A, 0x01}, rawPublic), 4);
    }

    static String verifierKey(String name, byte[] rawPublic) throws Exception {
        byte[] typed = new byte[33];
        typed[0] = 1;
        System.arraycopy(rawPublic, 0, typed, 1, 32);
        return name + "+" + HexFormat.of().formatHex(keyId(name, rawPublic)) + "+"
                + Base64.getEncoder().encodeToString(typed);
    }

    static String signNote(String text, String name, KeyPair pair) throws Exception {
        Signature s = Signature.getInstance("Ed25519");
        s.initSign(pair.getPrivate());
        s.update(text.getBytes(StandardCharsets.UTF_8));
        byte[] sig = s.sign();
        byte[] id = keyId(name, rawPublicKey(pair.getPublic()));
        byte[] both = new byte[4 + sig.length];
        System.arraycopy(id, 0, both, 0, 4);
        System.arraycopy(sig, 0, both, 4, sig.length);
        return text + "\n\u2014 " + name + " " + Base64.getEncoder().encodeToString(both) + "\n";
    }

    static String openNote(String note, String vkey) throws Exception {
        String[] k = vkey.split("\\+", 3);
        byte[] typed = Base64.getDecoder().decode(k[2]);
        byte[] raw = Arrays.copyOfRange(typed, 1, typed.length);
        if (typed[0] != 1 || !HexFormat.of().formatHex(keyId(k[0], raw)).equals(k[1])) {
            throw new IllegalStateException("verifier key id mismatch");
        }
        int split = note.lastIndexOf("\n\n");
        String text = note.substring(0, split + 1);
        for (String line : note.substring(split + 2).split("\n")) {
            String[] p = line.split(" ");
            if (!p[0].equals("\u2014") || !p[1].equals(k[0])) {
                continue;
            }
            byte[] both = Base64.getDecoder().decode(p[2]);
            if (!Arrays.equals(Arrays.copyOf(both, 4), keyId(k[0], raw))) {
                continue;
            }
            Signature s = Signature.getInstance("Ed25519");
            s.initVerify(publicKey(raw));
            s.update(text.getBytes(StandardCharsets.UTF_8));
            if (s.verify(Arrays.copyOfRange(both, 4, both.length))) {
                return text;
            }
        }
        throw new IllegalStateException("no valid signature from " + k[0]);
    }

    static void vectors() throws Exception {
        String vkey = "example.com/foo+530d903a+AekyeRrm56hApGFkyQR4ZCbV54Id2LKaANYcrnKv3U2k";
        String note = "This is an example message.\n\n\u2014 example.com/foo "
                + "Uw2QOkn8srV1yJGh2VYRlL1Tnagv1YEq6TfXppzi2ONncAlTgK7Ztg1ERYNZXsYjOBH3mFXmRKuwHjG1Yu72IneyaQM=\n";
        System.out.println("signed-note spec example verifies: "
                + openNote(note, vkey).equals("This is an example message.\n"));
        String[] hex = {"", "00", "10", "2021", "3031", "40414243", "5051525354555657",
            "606162636465666768696a6b6c6d6e6f"};
        List<byte[]> leaves = new ArrayList<>();
        for (String h : hex) {
            leaves.add(leafHash(HexFormat.of().parseHex(h)));
        }
        System.out.println("RFC 6962 root of 1 leaf:  " + HexFormat.of().formatHex(root(leaves, 0, 1)));
        System.out.println("RFC 6962 root of 8 leaves: " + HexFormat.of().formatHex(root(leaves, 0, 8)));
        System.out.println("path of tile 1234067: " + tilePath("0", 1234067, 256));
        System.out.println("path of partial tile 273 width 112: " + tilePath("0", 273, 112));
    }

    static byte[] entry(int i) {
        return ("{\"seq\":" + i + ",\"event\":\"login\",\"user\":\"user" + (i % 97) + "\"}")
                .getBytes(StandardCharsets.UTF_8);
    }

    static void write(Path dir, int n, String origin) throws Exception {
        Files.createDirectories(dir);
        KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Files.write(dir.resolve("private.key"), pair.getPrivate().getEncoded());
        Files.writeString(dir.resolve("origin"), origin);
        Files.writeString(dir.resolve("vkey"), verifierKey(origin, rawPublicKey(pair.getPublic())));
        List<byte[]> entries = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            entries.add(entry(i));
        }
        publish(dir, entries, origin, pair);
    }

    static void append(Path dir, int more) throws Exception {
        String origin = Files.readString(dir.resolve("origin"));
        String vkey = Files.readString(dir.resolve("vkey"));
        PrivateKey priv = KeyFactory.getInstance("Ed25519")
                .generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(dir.resolve("private.key"))));
        byte[] typed = Base64.getDecoder().decode(vkey.split("\\+", 3)[2]);
        KeyPair pair = new KeyPair(publicKey(Arrays.copyOfRange(typed, 1, 33)), priv);
        String[] cp = openNote(Files.readString(dir.resolve("checkpoint")), vkey).split("\n");
        int size = Integer.parseInt(cp[1]);
        List<byte[]> entries = readEntries(dir, size);
        for (int i = size; i < size + more; i++) {
            entries.add(entry(i));
        }
        publish(dir, entries, origin, pair);
    }

    static void forge(Path dir, int keep, int edit) throws Exception {
        String origin = Files.readString(dir.resolve("origin"));
        String vkey = Files.readString(dir.resolve("vkey"));
        PrivateKey priv = KeyFactory.getInstance("Ed25519")
                .generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(dir.resolve("private.key"))));
        byte[] typed = Base64.getDecoder().decode(vkey.split("\\+", 3)[2]);
        KeyPair pair = new KeyPair(publicKey(Arrays.copyOfRange(typed, 1, 33)), priv);
        String[] cp = openNote(Files.readString(dir.resolve("checkpoint")), vkey).split("\n");
        List<byte[]> entries = new ArrayList<>(readEntries(dir, Integer.parseInt(cp[1])).subList(0, keep));
        if (edit >= 0) {
            entries.set(edit, "{\"seq\":0,\"event\":\"nothing happened\"}".getBytes(StandardCharsets.UTF_8));
        }
        try (var walk = Files.walk(dir.resolve("tile"))) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        }
        publish(dir, entries, origin, pair);
    }

    static void publish(Path dir, List<byte[]> entries, String origin, KeyPair pair) throws Exception {
        int n = entries.size();
        List<byte[]> level = new ArrayList<>();
        for (byte[] e : entries) {
            level.add(leafHash(e));
        }
        List<byte[]> leaves = level;
        for (int b = 0; b * TILE_WIDTH < n; b++) {
            int end = Math.min(n, (b + 1) * TILE_WIDTH);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int i = b * TILE_WIDTH; i < end; i++) {
                byte[] e = entries.get(i);
                out.write(e.length >>> 8);
                out.write(e.length);
                out.write(e);
            }
            put(dir, tilePath("entries", b, end - b * TILE_WIDTH), out.toByteArray());
        }
        for (int l = 0; !level.isEmpty(); l++) {
            for (int t = 0; t * TILE_WIDTH < level.size(); t++) {
                int end = Math.min(level.size(), (t + 1) * TILE_WIDTH);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                for (int i = t * TILE_WIDTH; i < end; i++) {
                    out.write(level.get(i));
                }
                put(dir, tilePath(Integer.toString(l), t, end - t * TILE_WIDTH), out.toByteArray());
            }
            List<byte[]> next = new ArrayList<>();
            for (int t = 0; (t + 1) * TILE_WIDTH <= level.size(); t++) {
                next.add(root(level, t * TILE_WIDTH, (t + 1) * TILE_WIDTH));
            }
            level = next;
        }
        String text = origin + "\n" + n + "\n" + Base64.getEncoder().encodeToString(root(leaves, 0, n)) + "\n";
        Files.writeString(dir.resolve("checkpoint"), signNote(text, origin, pair));
        System.out.println("published " + n + " entries, checkpoint:\n" + text);
    }

    static void put(Path dir, String path, byte[] data) throws IOException {
        Path p = dir.resolve(path);
        Files.createDirectories(p.getParent());
        Files.write(p, data);
    }

    static List<byte[]> readEntries(Path dir, int size) throws Exception {
        List<byte[]> entries = new ArrayList<>();
        for (int b = 0; b * TILE_WIDTH < size; b++) {
            int width = Math.min(size - b * TILE_WIDTH, TILE_WIDTH);
            byte[] data = Files.readAllBytes(dir.resolve(tilePath("entries", b, width)));
            int pos = 0;
            while (pos < data.length) {
                int len = ((data[pos] & 0xff) << 8) | (data[pos + 1] & 0xff);
                entries.add(Arrays.copyOfRange(data, pos + 2, pos + 2 + len));
                pos += 2 + len;
            }
        }
        return entries;
    }

    static void verify(Path dir, Path pinned) throws Exception {
        String vkey = Files.readString(dir.resolve("vkey"));
        String[] cp = openNote(Files.readString(dir.resolve("checkpoint")), vkey).split("\n");
        int size = Integer.parseInt(cp[1]);
        List<byte[]> entries = readEntries(dir, size);
        if (entries.size() != size) {
            throw new IllegalStateException("FAIL: checkpoint says " + size + " entries, log holds " + entries.size());
        }
        List<byte[]> leaves = new ArrayList<>();
        for (byte[] e : entries) {
            leaves.add(leafHash(e));
        }
        String rootNow = Base64.getEncoder().encodeToString(root(leaves, 0, size));
        if (!rootNow.equals(cp[2])) {
            throw new IllegalStateException("FAIL: entries do not match the signed root hash");
        }
        System.out.println("OK: signature valid, " + size + " entries match the signed root hash");
        if (pinned != null) {
            String[] old = openNote(Files.readString(pinned), vkey).split("\n");
            int oldSize = Integer.parseInt(old[1]);
            if (oldSize > size) {
                throw new IllegalStateException(
                        "FAIL: log shrank from " + oldSize + " to " + size + " entries since the pinned checkpoint");
            }
            if (!Base64.getEncoder().encodeToString(root(leaves, 0, oldSize)).equals(old[2])) {
                throw new IllegalStateException(
                        "FAIL: the first " + oldSize + " entries differ from the pinned checkpoint");
            }
            System.out.println("OK: consistent with the pinned checkpoint of " + oldSize + " entries");
        }
    }
}
