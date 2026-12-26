import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.spi.DefaultThreadContextMap;
import org.apache.logging.log4j.util.SortedArrayStringMap;

public class Behave {

    interface Emptier {
        void empty(DefaultThreadContextMap map);
    }

    public static void main(final String[] args) throws Exception {
        final boolean inheritable = Boolean.getBoolean("log4j2.isThreadContextMapInheritable");
        System.out.println("inheritable=" + inheritable);
        state("never used", map -> {});
        state("put, remove", map -> {
            map.put("k", "v");
            map.remove("k");
        });
        state("put x2, removeAll", map -> {
            map.put("k", "v");
            map.put("k2", "v2");
            map.removeAll(Arrays.asList("k", "k2"));
        });
        state("put, clear", map -> {
            map.put("k", "v");
            map.clear();
        });

        final DefaultThreadContextMap left = new DefaultThreadContextMap();
        final DefaultThreadContextMap right = new DefaultThreadContextMap();
        left.put("k", "v");
        right.put("k", "v");
        System.out.println("two DefaultThreadContextMap instances holding {k=v}: equals=" + left.equals(right)
                + ", same hashCode=" + (left.hashCode() == right.hashCode()));
        left.clear();
        right.clear();

        final DefaultThreadContextMap parent = new DefaultThreadContextMap();
        parent.put("k", "v");
        parent.remove("k");
        System.out.println("child started after the parent was emptied sees: " + inChild(parent));
        parent.put("k", "again");
        System.out.println("child started after the parent put again sees: " + inChild(parent));
        final AtomicReference<String> out = new AtomicReference<>();
        final Thread child = new Thread(() -> {
            parent.remove("k");
            parent.put("c", "child");
            out.set(parent.getCopy().toString());
        });
        child.start();
        child.join();
        System.out.println("child removed the inherited key and put its own: child=" + out.get() + ", parent after="
                + parent.getCopy());
        parent.clear();

        System.out.println("ThreadContext.getThreadContextMap(): "
                + (ThreadContext.getThreadContextMap() == null
                        ? "null"
                        : "same object each call="
                                + (ThreadContext.getThreadContextMap() == ThreadContext.getThreadContextMap())));
        ThreadContext.put("k", "v");
        ThreadContext.remove("k");
        final Map<String, String> immutable = ThreadContext.getImmutableContext();
        System.out.println("ThreadContext after put, remove: isEmpty=" + ThreadContext.isEmpty() + ", getContext="
                + ThreadContext.getContext() + ", getImmutableContext=" + immutable + " empty=" + immutable.isEmpty()
                + ", containsKey=" + ThreadContext.containsKey("k") + ", get=" + ThreadContext.get("k"));
        try (CloseableThreadContext.Instance ignored = CloseableThreadContext.put("k", "v")) {
            System.out.println("inside CloseableThreadContext: " + ThreadContext.getContext());
        }
        System.out.println("after CloseableThreadContext.close: isEmpty=" + ThreadContext.isEmpty() + ", getContext="
                + ThreadContext.getContext());
        ThreadContext.put("outer", "o");
        try (CloseableThreadContext.Instance ignored = CloseableThreadContext.put("k", "v")) {
            System.out.println("inside nested CloseableThreadContext: " + ThreadContext.getContext());
        }
        System.out.println("after nested close: " + ThreadContext.getContext());
        ThreadContext.clearAll();
    }

    private static String inChild(final DefaultThreadContextMap map) throws Exception {
        final AtomicReference<String> out = new AtomicReference<>();
        final Thread child = new Thread(() -> out.set(map.getCopy() + " isEmpty=" + map.isEmpty()));
        child.start();
        child.join();
        return out.get();
    }

    private static void state(final String name, final Emptier emptier) {
        final DefaultThreadContextMap map = new DefaultThreadContextMap();
        emptier.empty(map);
        final List<String> out = new ArrayList<>();
        out.add("isEmpty=" + map.isEmpty());
        out.add("size=" + map.size());
        out.add("get=" + map.get("k"));
        out.add("containsKey=" + map.containsKey("k"));
        final Map<String, String> copy = map.getCopy();
        copy.put("probe", "p");
        out.add("getCopy=" + copy.getClass().getSimpleName() + " mutable, size after a put=" + copy.size());
        out.add("toMap=" + map.toMap());
        final Map<String, String> immutable = map.getImmutableMapOrNull();
        out.add("getImmutableMapOrNull=" + (immutable == null ? "null" : "non-null, size " + immutable.size()));
        out.add("toString=" + map);
        out.add("hashCode=" + map.hashCode());
        out.add("equals(itself)=" + map.equals(map));
        final DefaultThreadContextMap fresh = new DefaultThreadContextMap();
        out.add("equals(never-used DefaultThreadContextMap)=" + map.equals(fresh) + "/" + fresh.equals(map));
        final DefaultThreadContextMap emptied = new DefaultThreadContextMap();
        emptied.put("x", "y");
        emptied.remove("x");
        out.add("equals(DefaultThreadContextMap emptied by remove)=" + map.equals(emptied) + "/"
                + emptied.equals(map));
        out.add("equals(empty SortedArrayStringMap)=" + map.equals(new SortedArrayStringMap()));
        final int[] count = {0};
        map.forEach((k, v) -> count[0]++);
        out.add("forEach visits=" + count[0]);
        map.put("k", "after");
        out.add("put after: get=" + map.get("k") + " size=" + map.size() + " getImmutableMapOrNull="
                + map.getImmutableMapOrNull());
        map.remove("k");
        map.putAll(java.util.Collections.singletonMap("k", "viaPutAll"));
        out.add("remove then putAll: " + map.getCopy());
        map.clear();
        fresh.clear();
        emptied.clear();
        System.out.println("state [" + name + "]: " + String.join("; ", out));
    }
}
