import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipInputStream;

public class Counter {

    public static void main(String[] args) throws Exception {
        final Path dir = Paths.get(args[0]);
        final int written = Integer.parseInt(args[1]);
        final BitSet seen = new BitSet(written + 1);
        long lines = 0;
        long duplicates = 0;
        long unparsed = 0;
        int plain = 0;
        int compressed = 0;
        final List<String> other = new ArrayList<>();
        final List<String> unreadable = new ArrayList<>();
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        }
        for (Path file : files) {
            final String name = file.getFileName().toString();
            final boolean gz = name.endsWith(".gz");
            final boolean zip = name.endsWith(".zip");
            if (!gz && !zip && !name.endsWith(".log")) {
                other.add(name);
                continue;
            }
            if (gz || zip) {
                compressed++;
            } else {
                plain++;
            }
            try (InputStream raw = Files.newInputStream(file)) {
                final InputStream in;
                if (gz) {
                    in = new GZIPInputStream(raw);
                } else if (zip) {
                    final ZipInputStream zipIn = new ZipInputStream(raw);
                    zipIn.getNextEntry();
                    in = zipIn;
                } else {
                    in = raw;
                }
                final BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null) {
                    lines++;
                    final int end = line.indexOf("  -  ");
                    if (end <= 0) {
                        unparsed++;
                        continue;
                    }
                    final int number = Integer.parseInt(line.substring(0, end));
                    if (seen.get(number)) {
                        duplicates++;
                    }
                    seen.set(number);
                }
            } catch (Exception e) {
                unreadable.add(name + ": " + e);
            }
        }
        final int distinct = seen.cardinality();
        int ranges = 0;
        int firstMissing = 0;
        int lastMissing = 0;
        for (int i = seen.nextClearBit(1); i <= written; i = seen.nextClearBit(i)) {
            final int next = seen.nextSetBit(i);
            final int end = next < 0 || next > written ? written : next - 1;
            ranges++;
            if (firstMissing == 0) {
                firstMissing = i;
            }
            lastMissing = end;
            if (next < 0) {
                break;
            }
            i = next;
        }
        System.out.println("written=" + written + " lines=" + lines + " distinct=" + distinct + " missing="
                + (written - distinct) + " missingRanges=" + ranges + " firstMissing=" + firstMissing
                + " lastMissing=" + lastMissing + " duplicates=" + duplicates + " unparsed=" + unparsed
                + " plainFiles=" + plain + " compressedFiles=" + compressed + " otherFiles=" + other.size()
                + other.stream().limit(3).collect(Collectors.toList()) + " unreadable=" + unreadable.size()
                + unreadable.stream().limit(3).collect(Collectors.toList()));
    }
}
