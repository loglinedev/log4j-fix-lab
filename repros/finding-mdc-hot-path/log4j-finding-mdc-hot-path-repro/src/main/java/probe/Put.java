package probe;

import java.util.Map;
import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.ThreadContext;

public final class Put {
    interface Op {
        void run(int i);
    }

    private static final String[] VALUES = {"value-a-abcdefgh", "value-b-abcdefgh"};
    private static volatile Object sink;
    private static Map<String, String> saved;

    public static void main(final String[] args) {
        final String label = args[0];
        Alloc.watchdog();
        final Object map = ThreadContext.getThreadContextMap();
        final String mapName = map == null ? "DefaultThreadContextMap" : map.getClass().getSimpleName();
        final int warm = Integer.getInteger("probe.warm", 300_000);
        final int count = Integer.getInteger("probe.n", 300_000);
        for (final int size : new int[] {5, 20}) {
            measure(label, mapName, size, "empty-loop", i -> sink = VALUES[i & 1], warm, count);
            measure(label, mapName, size, "put-existing-key", i -> ThreadContext.put("key00", VALUES[i & 1]), warm, count);
            measure(
                    label,
                    mapName,
                    size,
                    "put-then-remove",
                    i -> {
                        ThreadContext.put("request", VALUES[i & 1]);
                        ThreadContext.remove("request");
                    },
                    warm,
                    count);
            measure(
                    label,
                    mapName,
                    size,
                    "closeable-put-close",
                    i -> {
                        try (CloseableThreadContext.Instance scope = CloseableThreadContext.put("request", VALUES[i & 1])) {
                            sink = scope;
                        }
                    },
                    warm,
                    count);
            measure(label, mapName, size, "getImmutableContext", i -> sink = ThreadContext.getImmutableContext(), warm, count);
            measure(label, mapName, size, "getContext-copy", i -> sink = ThreadContext.getContext(), warm, count);
            Alloc.fill(size);
            saved = ThreadContext.getContext();
            measure(
                    label,
                    mapName,
                    size,
                    "clear-then-putAll",
                    i -> {
                        ThreadContext.clearMap();
                        ThreadContext.putAll(saved);
                    },
                    warm,
                    count);
        }
    }

    private static void measure(
            final String label,
            final String mapName,
            final int size,
            final String name,
            final Op op,
            final int warm,
            final int count) {
        Alloc.fill(size);
        for (int i = 0; i < warm; i++) {
            op.run(i);
        }
        final long[] bytes = new long[3];
        for (int round = 0; round < bytes.length; round++) {
            final long before = Alloc.THREADS.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < count; i++) {
                op.run(i);
            }
            bytes[round] = Alloc.THREADS.getCurrentThreadAllocatedBytes() - before;
        }
        System.out.printf("RESULT %s entries=%d op=%s B_per_op=%s map=%s%n", label, size, name, Alloc.range(bytes, count), mapName);
    }
}
