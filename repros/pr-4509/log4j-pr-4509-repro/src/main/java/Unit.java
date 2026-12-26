import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.apache.logging.log4j.util.SortedArrayStringMap;

public class Unit {
    interface Case {
        String run() throws Exception;
    }

    private static int failed;

    public static void main(final String[] args) throws Exception {
        final Path serDir = Paths.get(args[0]);
        final String label = args[1];
        run("U1 reused small map, putAll from a capacity-16 map with 4 entries, put a 5th (the PR's test)", () -> {
            final SortedArrayStringMap reused = reusedFull();
            reused.putValue("e", "5");
            return check(reused, 5);
        });
        run("U2 copy constructor from a non-empty map, then 20 new keys", () -> {
            final SortedArrayStringMap copy = new SortedArrayStringMap(source(16, 4));
            grow(copy, 20);
            return check(copy, 24);
        });
        run("U3 copy constructor from an empty capacity-16 map, then put", () -> {
            final SortedArrayStringMap copy = new SortedArrayStringMap(new SortedArrayStringMap(16));
            copy.putValue("a", "1");
            return check(copy, 1) + " capacity=" + capacity(copy) + " threshold=" + threshold(copy);
        });
        run("U4 new map, putAll from a 5-entry map, then 20 new keys", () -> {
            final SortedArrayStringMap map = new SortedArrayStringMap();
            map.putAll(source(8, 5));
            grow(map, 20);
            return check(map, 25);
        });
        run("U5 reused small map, putAll from a map that does not fit, then 20 new keys", () -> {
            final SortedArrayStringMap reused = new SortedArrayStringMap(4);
            reused.putValue("x", "x");
            reused.clear();
            reused.putAll(source(8, 5));
            grow(reused, 20);
            return check(reused, 25);
        });
        run("U6 map reused after a merge, putAll into it again, then 20 new keys", () -> {
            final SortedArrayStringMap map = new SortedArrayStringMap(16);
            map.putValue("x", "x");
            map.putAll(source(4, 1));
            final String afterMerge = "after merge capacity=" + capacity(map) + " threshold=" + threshold(map);
            map.clear();
            map.putAll(source(16, 2));
            final String afterReuse = " after reuse capacity=" + capacity(map) + " threshold=" + threshold(map);
            grow(map, 20);
            return check(map, 22) + " " + afterMerge + afterReuse;
        });
        run("U7 source with a null key", () -> {
            final SortedArrayStringMap source = source(16, 3);
            source.putValue(null, "nullValue");
            final SortedArrayStringMap reused = new SortedArrayStringMap(4);
            reused.putValue("x", "x");
            reused.clear();
            reused.putAll(source);
            reused.putValue("zz", "5");
            return check(reused, 5) + " null->" + reused.getValue(null);
        });
        run("U8 frozen target still rejects putAll", () -> {
            final SortedArrayStringMap frozen = new SortedArrayStringMap(4);
            frozen.putValue("x", "x");
            frozen.freeze();
            try {
                frozen.putAll(source(16, 4));
                return "FAIL no exception";
            } catch (UnsupportedOperationException e) {
                return "ok " + e.getMessage();
            }
        });
        run("U9 reused full map: remove one, put two", () -> {
            final SortedArrayStringMap reused = reusedFull();
            reused.remove("k0");
            reused.putValue("e", "5");
            reused.putValue("f", "6");
            return check(reused, 5);
        });
        run("U10 reused full map serialized and read back on the same version, then put", () -> {
            final SortedArrayStringMap reused = reusedFull();
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(reused);
            }
            Files.createDirectories(serDir);
            Files.write(serDir.resolve(label + ".ser"), bytes.toByteArray());
            final SortedArrayStringMap back = read(bytes.toByteArray());
            final String state = "capacity=" + capacity(back) + " threshold=" + threshold(back);
            back.putValue("e", "5");
            return check(back, 5) + " " + state;
        });
        try (java.util.stream.Stream<Path> files = Files.list(serDir)) {
            for (final Path file : (Iterable<Path>) files.sorted()::iterator) {
                if (file.getFileName().toString().equals(label + ".ser")) {
                    continue;
                }
                run("U11 stream written by " + file.getFileName() + " read on this version, then put", () -> {
                    final SortedArrayStringMap back;
                    try {
                        back = read(Files.readAllBytes(file));
                    } catch (Exception e) {
                        return "not readable on this version: " + e;
                    }
                    final String state = "capacity=" + capacity(back) + " threshold=" + threshold(back);
                    try {
                        back.putValue("e", "5");
                    } catch (RuntimeException e) {
                        return "FAIL " + state + " " + e;
                    }
                    return check(back, 5) + " " + state;
                });
            }
        }
        run("U12 20000 random single-threaded sequences against a TreeMap model", Unit::random);
        System.out.println(failed == 0 ? "UNIT PASS" : "UNIT FAIL " + failed + " case(s)");
    }

    private static void run(final String name, final Case body) {
        String result;
        try {
            result = body.run();
        } catch (Throwable t) {
            result = "FAIL " + t;
        }
        if (result.startsWith("FAIL")) {
            failed++;
        }
        System.out.println(name + ": " + result);
    }

    private static SortedArrayStringMap source(final int capacity, final int entries) {
        final SortedArrayStringMap source = new SortedArrayStringMap(capacity);
        for (int i = 0; i < entries; i++) {
            source.putValue("k" + i, "v" + i);
        }
        return source;
    }

    private static SortedArrayStringMap reusedFull() {
        final SortedArrayStringMap reused = new SortedArrayStringMap(4);
        reused.putValue("x", "x");
        reused.clear();
        reused.putAll(source(16, 4));
        return reused;
    }

    private static void grow(final SortedArrayStringMap map, final int count) {
        for (int i = 0; i < count; i++) {
            map.putValue("n" + i, "w" + i);
        }
    }

    private static String check(final SortedArrayStringMap map, final int expectedSize) {
        if (map.size() != expectedSize) {
            return "FAIL size " + map.size() + " expected " + expectedSize;
        }
        String previous = null;
        for (int i = 0; i < map.size(); i++) {
            final String key = map.getKeyAt(i);
            if (i > 0 && previous != null && (key == null || previous.compareTo(key) >= 0)) {
                return "FAIL order at " + i;
            }
            if (map.getValue(key) != map.getValueAt(i)) {
                return "FAIL lookup of " + key;
            }
            previous = key;
        }
        return "ok size=" + expectedSize;
    }

    private static SortedArrayStringMap read(final byte[] bytes) throws Exception {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return (SortedArrayStringMap) in.readObject();
        }
    }

    private static int capacity(final SortedArrayStringMap map) throws Exception {
        final Field keys = SortedArrayStringMap.class.getDeclaredField("keys");
        keys.setAccessible(true);
        return ((String[]) keys.get(map)).length;
    }

    private static int threshold(final SortedArrayStringMap map) throws Exception {
        final Field threshold = SortedArrayStringMap.class.getDeclaredField("threshold");
        threshold.setAccessible(true);
        return threshold.getInt(map);
    }

    private static String random() throws Exception {
        final Random random = new Random(4509);
        int threw = 0;
        int mismatched = 0;
        int overCapacity = 0;
        String firstFailure = "";
        final int sequences = 20000;
        for (int s = 0; s < sequences; s++) {
            SortedArrayStringMap map = new SortedArrayStringMap(1 << random.nextInt(4));
            final TreeMap<String, String> model = new TreeMap<>();
            final StringBuilder trace = new StringBuilder();
            boolean bad = false;
            try {
                for (int step = 0; step < 40 && !bad; step++) {
                    final int op = random.nextInt(10);
                    if (op < 4) {
                        final String key = "k" + random.nextInt(24);
                        trace.append("put ").append(key).append("; ");
                        map.putValue(key, key);
                        model.put(key, key);
                    } else if (op < 5) {
                        final String key = "k" + random.nextInt(24);
                        trace.append("remove ").append(key).append("; ");
                        map.remove(key);
                        model.remove(key);
                    } else if (op < 6) {
                        trace.append("clear; ");
                        map.clear();
                        model.clear();
                    } else if (op < 9) {
                        final int capacity = 1 << random.nextInt(6);
                        final int entries = random.nextInt(12);
                        final SortedArrayStringMap other = new SortedArrayStringMap(capacity);
                        for (int i = 0; i < entries; i++) {
                            final String key = "k" + random.nextInt(24);
                            other.putValue(key, "o" + key);
                            model.put(key, "o" + key);
                        }
                        trace.append("putAll cap ")
                                .append(capacity)
                                .append(" size ")
                                .append(other.size())
                                .append("; ");
                        map.putAll(other);
                    } else {
                        trace.append("copy; ");
                        map = new SortedArrayStringMap(map);
                    }
                    if (threshold(map) > capacity(map) && capacity(map) > 0) {
                        overCapacity++;
                    }
                    if (map.size() != model.size()) {
                        bad = true;
                    }
                }
                if (!bad) {
                    int i = 0;
                    for (final Map.Entry<String, String> entry : model.entrySet()) {
                        if (!entry.getKey().equals(map.getKeyAt(i)) || !entry.getValue().equals(map.getValueAt(i))) {
                            bad = true;
                        }
                        i++;
                    }
                }
                if (bad) {
                    mismatched++;
                }
            } catch (RuntimeException e) {
                threw++;
                if (firstFailure.isEmpty()) {
                    firstFailure = " first: " + trace + "-> " + e;
                }
            }
        }
        final String counts = "threw " + threw + " of " + sequences + ", wrong content " + mismatched
                + ", steps with threshold above array length " + overCapacity;
        return (threw == 0 && mismatched == 0 ? "ok " : "FAIL ") + counts
                + firstFailure.substring(0, Math.min(400, firstFailure.length()));
    }
}
