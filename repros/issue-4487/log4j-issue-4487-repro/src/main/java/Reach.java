import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.apache.commons.compress.compressors.CompressorStreamFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;

public final class Reach {

    private static final String PAD = " 0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789abcdefghijklmnopqrstuvw";

    public static void main(final String[] args) throws Exception {
        final File dir = new File(args[0]);
        final int first = Integer.parseInt(args[1]);
        final int count = Integer.parseInt(args[2]);
        final long millis = Long.parseLong(args[3]);
        final boolean verify = Boolean.parseBoolean(args[4]);
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final Logger logger = LogManager.getLogger("reach");
        int last = first - 1;
        if (millis > 0) {
            final long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
            while (System.nanoTime() < end) {
                logger.info("line-" + (++last) + PAD);
            }
        } else {
            for (int i = 0; i < count; i++) {
                logger.info("line-" + (++last) + PAD);
            }
        }
        ctx.stop(30, TimeUnit.SECONDS);
        System.out.println("log4j-core       " + jar(LoggerContext.class));
        System.out.println("commons-compress " + jar(CompressorStreamFactory.class));
        System.out.println("zstd-jni         " + jar(com.github.luben.zstd.ZstdInputStream.class));
        System.out.println("logged           line-" + first + " to line-" + last);
        if (!verify) {
            System.out.println("REACH first start done, last=" + last);
            return;
        }
        final List<File> files = new ArrayList<>();
        collect(dir, files);
        final StringBuilder listing = new StringBuilder();
        final BitSet seen = new BitSet(last + 1);
        int archives = 0;
        int emptyArchives = 0;
        int unreadable = 0;
        int uncompressed = 0;
        long bad = 0;
        long duplicates = 0;
        for (final File f : files) {
            listing.append(' ').append(f.getName()).append('=').append(f.length()).append('B');
            final boolean zst = f.getName().endsWith(".zst");
            if (zst) {
                archives++;
                if (f.length() == 0) {
                    emptyArchives++;
                    continue;
                }
            } else {
                uncompressed++;
            }
            try (InputStream raw = Files.newInputStream(f.toPath());
                    InputStream in = zst ? new com.github.luben.zstd.ZstdInputStream(raw) : raw;
                    BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    final int n = parse(line);
                    if (n < 1 || n > last) {
                        bad++;
                    } else if (seen.get(n)) {
                        duplicates++;
                    } else {
                        seen.set(n);
                    }
                }
            } catch (final Throwable e) {
                unreadable++;
                listing.append("(UNREADABLE ").append(e.getClass().getSimpleName()).append(')');
            }
        }
        final int found = seen.cardinality();
        final boolean ok = archives >= 1
                && emptyArchives == 0
                && unreadable == 0
                && uncompressed <= 1
                && bad == 0
                && duplicates == 0
                && found == last;
        System.out.println("REACH files:" + listing);
        System.out.printf(
                "REACH %s archives=%d emptyArchives=%d unreadable=%d uncompressedFiles=%d (the active file is 1) linesFound=%d/%d badLines=%d duplicates=%d%n",
                ok ? "PASS" : "FAIL", archives, emptyArchives, unreadable, uncompressed, found, last, bad, duplicates);
    }

    private static void collect(final File dir, final List<File> out) {
        final File[] list = dir.listFiles();
        if (list == null) {
            return;
        }
        Arrays.sort(list);
        for (final File f : list) {
            if (f.isDirectory()) {
                collect(f, out);
            } else {
                out.add(f);
            }
        }
    }

    private static int parse(final String line) {
        if (!line.startsWith("line-") || !line.endsWith(PAD)) {
            return -1;
        }
        try {
            return Integer.parseInt(line.substring(5, line.length() - PAD.length()));
        } catch (final NumberFormatException e) {
            return -1;
        }
    }

    private static String jar(final Class<?> type) {
        return new File(type.getProtectionDomain().getCodeSource().getLocation().getPath()).getName();
    }
}
