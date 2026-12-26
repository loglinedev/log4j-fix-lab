import java.lang.ref.Reference;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

public final class Peek {

    private Peek() {}

    public static ThreadLocal<?> threadLocalOf(final Object holder) throws Exception {
        for (Class<?> c = holder.getClass(); c != null; c = c.getSuperclass()) {
            for (final Field f : c.getDeclaredFields()) {
                if (ThreadLocal.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return (ThreadLocal<?>) f.get(holder);
                }
            }
        }
        return null;
    }

    public static ThreadLocal<?> staticThreadLocalOf(final Class<?> c) throws Exception {
        for (final Field f : c.getDeclaredFields()) {
            if (ThreadLocal.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                return (ThreadLocal<?>) f.get(null);
            }
        }
        return null;
    }

    public static String entryFor(final Thread thread, final ThreadLocal<?> key) throws Exception {
        for (final String mapField : new String[] {"threadLocals", "inheritableThreadLocals"}) {
            for (final Object[] e : entries(thread, mapField)) {
                if (e[0] == key) {
                    return "present in " + mapField + ", value=" + describe(e[1]);
                }
            }
        }
        return "absent";
    }

    public static List<String> loadedBy(final Thread thread, final ClassLoader loader) throws Exception {
        final List<String> out = new ArrayList<>();
        for (final String mapField : new String[] {"threadLocals", "inheritableThreadLocals"}) {
            for (final Object[] e : entries(thread, mapField)) {
                final boolean keyHit = e[0] != null && e[0].getClass().getClassLoader() == loader;
                final boolean valueHit = e[1] != null && e[1].getClass().getClassLoader() == loader;
                if (keyHit || valueHit) {
                    out.add(mapField + ": key " + (e[0] == null ? "null" : e[0].getClass().getName())
                            + (keyHit ? " (weak, child-loaded class)" : " (weak)") + ", value "
                            + describe(e[1]) + (valueHit ? " (strong, child-loaded class)" : " (strong)"));
                }
            }
        }
        return out;
    }

    private static List<Object[]> entries(final Thread thread, final String mapField) throws Exception {
        final List<Object[]> out = new ArrayList<>();
        final Field mapF = Thread.class.getDeclaredField(mapField);
        mapF.setAccessible(true);
        final Object map = mapF.get(thread);
        if (map == null) {
            return out;
        }
        final Field tableF = map.getClass().getDeclaredField("table");
        tableF.setAccessible(true);
        final Object[] table = (Object[]) tableF.get(map);
        for (final Object entry : table) {
            if (entry == null) {
                continue;
            }
            final Field valueF = entry.getClass().getDeclaredField("value");
            valueF.setAccessible(true);
            out.add(new Object[] {((Reference<?>) entry).get(), valueF.get(entry)});
        }
        return out;
    }

    public static String describe(final Object value) {
        if (value == null) {
            return "null";
        }
        if (value.getClass().isArray()) {
            final int n = Array.getLength(value);
            final StringBuilder sb = new StringBuilder(value.getClass().getComponentType().getSimpleName())
                    .append('[')
                    .append(n)
                    .append("]{");
            for (int i = 0; i < n && i < 9; i++) {
                sb.append(i == 0 ? "" : ",").append(Array.get(value, i));
            }
            return sb.append(n > 9 ? ",..." : "").append('}').toString();
        }
        return value.getClass().getName() + "(" + value + ")";
    }
}
