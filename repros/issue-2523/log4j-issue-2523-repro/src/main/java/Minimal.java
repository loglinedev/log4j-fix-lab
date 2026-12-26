import java.util.Arrays;
import org.apache.logging.log4j.spi.DefaultThreadContextMap;

public class Minimal {

    public static void main(final String[] args) throws Exception {
        final DefaultThreadContextMap map = new DefaultThreadContextMap();
        final ThreadLocal<?> local = Peek.threadLocalOf(map);
        final Thread thread = Thread.currentThread();
        System.out.println("new map: " + Peek.entryFor(thread, local));
        map.put("key", "value");
        System.out.println("put: " + Peek.entryFor(thread, local));
        map.remove("key");
        System.out.println("remove (last key): " + Peek.entryFor(thread, local));
        map.put("key", "value");
        map.put("key2", "value2");
        map.removeAll(Arrays.asList("key", "key2"));
        System.out.println("put, put, removeAll (both keys): " + Peek.entryFor(thread, local));
        map.put("key", "value");
        map.clear();
        System.out.println("put, clear: " + Peek.entryFor(thread, local));
        System.out.println("isEmpty=" + map.isEmpty() + ", then: " + Peek.entryFor(thread, local));
    }
}
