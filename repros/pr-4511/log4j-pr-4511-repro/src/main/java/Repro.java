import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import org.apache.commons.compress.compressors.CompressorStreamFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.RollingFileAppender;

public final class Repro {

    private static final String[] CASES = {"zst", "zstL5", "zstNeg5", "zstL22", "zstL23", "bz2", "deflate", "xz", "gz"};
    private static final int SEGMENT = 50;
    private static final int ROLLOVERS = 2;

    public static void main(final String[] args) throws Exception {
        final File out = new File(args[0]);
        final File expectedDir = new File(out, "expected");
        Files.createDirectories(expectedDir.toPath());
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final java.util.List<String> present = new java.util.ArrayList<>();
        for (final String name : CASES) {
            final RollingFileAppender appender = ctx.getConfiguration().getAppender(name);
            if (appender == null) {
                continue;
            }
            present.add(name);
            final Logger logger = LogManager.getLogger(name);
            int n = 0;
            for (int r = 0; r <= ROLLOVERS; r++) {
                if (r > 0) {
                    appender.getManager().rollover();
                    Thread.sleep(100);
                }
                final StringBuilder segment = new StringBuilder();
                for (int i = 0; i < SEGMENT; i++) {
                    final String line = String.format("%s-line-%04d", name, ++n);
                    logger.info(line);
                    segment.append(line).append(System.lineSeparator());
                }
                Files.write(
                        new File(expectedDir, name + "-" + (r + 1) + ".txt").toPath(),
                        segment.toString().getBytes(StandardCharsets.UTF_8));
            }
        }
        ctx.stop(30, TimeUnit.SECONDS);
        System.out.println("log4j-core       " + jar(LoggerContext.class));
        System.out.println("commons-compress " + jar(CompressorStreamFactory.class));
        System.out.println("zstd-jni         " + jar(com.github.luben.zstd.ZstdInputStream.class));
        System.out.println("os.arch          " + System.getProperty("os.name") + " " + System.getProperty("os.arch")
                + ", java " + System.getProperty("java.version"));
        System.out.println("zstd native      " + nativeLevels());
        int zstFail = 0;
        int controlFail = 0;
        for (final String name : present) {
            final boolean ok = report(name, new File(out, name), expectedDir);
            if (!ok) {
                if (name.startsWith("zst")) {
                    zstFail++;
                } else {
                    controlFail++;
                }
            }
        }
        System.out.println("CELL zst=" + (zstFail == 0 ? "PASS" : "FAIL(" + zstFail + ")") + " controls="
                + (controlFail == 0 ? "PASS" : "FAIL(" + controlFail + ")"));
    }

    private static String nativeLevels() {
        try {
            final Class<?> zstd = Class.forName("com.github.luben.zstd.Zstd");
            return "min=" + zstd.getMethod("minCompressionLevel").invoke(null) + " max="
                    + zstd.getMethod("maxCompressionLevel").invoke(null) + " default="
                    + zstd.getMethod("defaultCompressionLevel").invoke(null);
        } catch (final Throwable e) {
            final Throwable cause = e.getCause() == null ? e : e.getCause();
            return "unavailable: " + cause.getClass().getSimpleName();
        }
    }

    private static String jar(final Class<?> type) {
        return new File(type.getProtectionDomain().getCodeSource().getLocation().getPath()).getName();
    }

    private static boolean report(final String name, final File dir, final File expectedDir) throws Exception {
        final StringBuilder files = new StringBuilder();
        final StringBuilder detail = new StringBuilder();
        final File[] list = dir.listFiles();
        int leftovers = 0;
        if (list != null) {
            Arrays.sort(list);
            for (final File f : list) {
                files.append(' ').append(f.getName()).append('=').append(f.length()).append('B');
                if (!f.getName().equals("app.log") && f.getName().endsWith(".log")) {
                    leftovers++;
                }
            }
        }
        int nonEmpty = 0;
        int equal = 0;
        for (int i = 1; i <= ROLLOVERS; i++) {
            final byte[] expected = Files.readAllBytes(new File(expectedDir, name + "-" + i + ".txt").toPath());
            File archive = null;
            if (list != null) {
                for (final File f : list) {
                    if (f.getName().startsWith("app-" + i + ".log.")) {
                        archive = f;
                    }
                }
            }
            if (archive == null) {
                detail.append(" app-").append(i).append("=missing");
                continue;
            }
            if (archive.length() > 0) {
                nonEmpty++;
            }
            try {
                final byte[] actual = decode(archive);
                if (Arrays.equals(expected, actual)) {
                    equal++;
                    detail.append(" app-").append(i).append("=sha256:").append(sha256(actual), 0, 12);
                } else {
                    detail.append(" app-")
                            .append(i)
                            .append("=DIFFERS(")
                            .append(actual.length)
                            .append(" of ")
                            .append(expected.length)
                            .append(" bytes)");
                }
            } catch (final Throwable e) {
                detail.append(" app-").append(i).append("=UNREADABLE(").append(e.getClass().getSimpleName()).append(')');
            }
        }
        final byte[] current = Files.readAllBytes(new File(dir, "app.log").toPath());
        final byte[] expectedCurrent =
                Files.readAllBytes(new File(expectedDir, name + "-" + (ROLLOVERS + 1) + ".txt").toPath());
        final boolean currentOk = Arrays.equals(current, expectedCurrent);
        final boolean ok = nonEmpty == ROLLOVERS && equal == ROLLOVERS && leftovers == 0 && currentOk;
        System.out.printf(
                "%s %-8s nonEmptyArchives=%d/%d bytesEqualAfterDecompress=%d/%d uncompressedLeftovers=%d current=%s%s files:%s%n",
                ok ? "PASS" : "FAIL",
                name,
                nonEmpty,
                ROLLOVERS,
                equal,
                ROLLOVERS,
                leftovers,
                currentOk ? "ok" : "DIFFERS",
                detail,
                files);
        return ok;
    }

    private static byte[] decode(final File f) throws Exception {
        try (InputStream raw = Files.newInputStream(f.toPath());
                InputStream in = open(f.getName(), raw);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            final byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        }
    }

    private static InputStream open(final String fileName, final InputStream raw) throws Exception {
        if (fileName.endsWith(".gz")) {
            return new GZIPInputStream(raw);
        }
        if (fileName.endsWith(".zst")) {
            return new com.github.luben.zstd.ZstdInputStream(raw);
        }
        if (fileName.endsWith(".bz2")) {
            return new CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.BZIP2, raw);
        }
        if (fileName.endsWith(".deflate")) {
            return new CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.DEFLATE, raw);
        }
        if (fileName.endsWith(".xz")) {
            return new CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.XZ, raw);
        }
        throw new java.io.IOException("unknown extension");
    }

    private static String sha256(final byte[] bytes) throws Exception {
        final StringBuilder sb = new StringBuilder();
        for (final byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
