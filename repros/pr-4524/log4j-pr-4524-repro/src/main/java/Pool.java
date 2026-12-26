import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Pool {

    private static final Logger LOG = LogManager.getLogger("pool");
    private static ThreadLocal<?> mapLocal;
    private static ThreadLocal<?> stackLocal;
    private static Collection<String> stack;

    interface Op {
        void run() throws Exception;
    }

    @SuppressWarnings("unchecked")
    public static void main(final String[] args) throws Exception {
        final Field mapField = ThreadContext.class.getDeclaredField("contextMap");
        mapField.setAccessible(true);
        final Object map = mapField.get(null);
        final Field stackField = ThreadContext.class.getDeclaredField("contextStack");
        stackField.setAccessible(true);
        stack = (Collection<String>) stackField.get(null);
        mapLocal = Peek.threadLocalOf(map);
        stackLocal = Peek.staticThreadLocalOf(stack.getClass());
        System.out.println("map class: " + map.getClass().getName() + ", ThreadLocal class: "
                + mapLocal.getClass().getName());
        System.out.println("stack class: " + stack.getClass().getName());
        System.out.println("ThreadContext.getThreadContextMap(): "
                + (ThreadContext.getThreadContextMap() == null
                        ? "null"
                        : ThreadContext.getThreadContextMap().getClass().getName() + ", same object each call="
                                + (ThreadContext.getThreadContextMap() == ThreadContext.getThreadContextMap())
                                + ", same object as the map=" + (ThreadContext.getThreadContextMap() == map)));

        for (final String workload : new String[] {"put-log-remove", "put-log-remove-log", "closeable-put-push-log"}) {
            workload(workload);
        }

        single("m01 put, remove (last key)", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.remove("k");
        });
        single("m02 put, put, removeAll (both keys)", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.put("k2", "v2");
            ThreadContext.removeAll(Arrays.asList("k", "k2"));
        });
        single("m03 put, clearMap", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.clearMap();
        });
        single("m04 putAll(empty map) on an unused thread", () -> ThreadContext.putAll(Collections.emptyMap()));
        single("m05 CloseableThreadContext.put, close (restores an empty state)", () -> {
            try (CloseableThreadContext.Instance ignored = CloseableThreadContext.put("k", "v")) {
                ThreadContext.containsKey("k");
            }
        });
        single("m06 put, remove, isEmpty()", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.remove("k");
            ThreadContext.isEmpty();
        });
        single("m07 put, remove, one log event", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.remove("k");
            LOG.info("after-remove");
        });
        single("m08 put, remove, remove again", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.remove("k");
            ThreadContext.remove("k");
        });
        single("m09 remove on an unused thread", () -> ThreadContext.remove("k"));
        single("m10 get on an unused thread", () -> ThreadContext.get("k"));
        single("m11 put, remove, put (not empty)", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.remove("k");
            ThreadContext.put("k", "v");
        });
        single("m12 put, put, remove one (not empty)", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.put("k2", "v2");
            ThreadContext.remove("k");
        });
        single("m13 put, removeAll of a key that is absent (not empty)", () -> {
            ThreadContext.put("k", "v");
            ThreadContext.removeAll(Arrays.asList("zz"));
        });
        single("s01 push, pop", () -> {
            ThreadContext.push("m");
            ThreadContext.pop();
        });
        single("s02 push, clearStack", () -> {
            ThreadContext.push("m");
            ThreadContext.clearStack();
        });
        single("s03 CloseableThreadContext.push, close", () -> {
            try (CloseableThreadContext.Instance ignored = CloseableThreadContext.push("m")) {
                ThreadContext.peek();
            }
        });
        single("s04 push, trim(0)", () -> {
            ThreadContext.push("m");
            ThreadContext.trim(0);
        });
        single("s05 push, stack.remove(o)", () -> {
            ThreadContext.push("m");
            stack.remove("m");
        });
        single("s06 push, stack.removeAll", () -> {
            ThreadContext.push("m");
            stack.removeAll(Arrays.asList("m"));
        });
        single("s07 push, stack.retainAll(other)", () -> {
            ThreadContext.push("m");
            stack.retainAll(Arrays.asList("other"));
        });
        single("s08 peek on an unused thread", ThreadContext::peek);
        single("s09 push, pop, push (not empty)", () -> {
            ThreadContext.push("m");
            ThreadContext.pop();
            ThreadContext.push("m");
        });
        LogManager.shutdown();
        final List<String> lines = Files.readAllLines(Paths.get(System.getProperty("out.file")));
        long withId = 0;
        long done = 0;
        long doneWithId = 0;
        long wrong = 0;
        for (final String line : lines) {
            final int bar = line.indexOf('|');
            final String id = line.substring(0, bar);
            final String msg = line.substring(bar + 1);
            if (msg.startsWith("request ")) {
                if (id.equals(msg.substring(8))) {
                    withId++;
                } else {
                    wrong++;
                }
            } else if (msg.equals("done")) {
                done++;
                if (!id.isEmpty()) {
                    doneWithId++;
                }
            }
        }
        System.out.println("log file: " + lines.size() + " lines, request lines with the right requestId=" + withId
                + ", with a wrong one=" + wrong + ", lines written after the remove=" + done
                + ", of those still carrying a requestId=" + doneWithId);
    }

    private static void workload(final String kind) throws Exception {
        final int threads = 4;
        final int requests = 1000;
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        final List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            final String id = kind + "-" + i;
            futures.add(pool.submit(() -> {
                switch (kind) {
                    case "put-log-remove":
                        ThreadContext.put("requestId", id);
                        try {
                            LOG.info("request " + id);
                        } finally {
                            ThreadContext.remove("requestId");
                        }
                        break;
                    case "put-log-remove-log":
                        ThreadContext.put("requestId", id);
                        try {
                            LOG.info("request " + id);
                        } finally {
                            ThreadContext.remove("requestId");
                        }
                        LOG.info("done");
                        break;
                    default:
                        try (CloseableThreadContext.Instance ignored =
                                CloseableThreadContext.put("requestId", id).push("op")) {
                            LOG.info("request " + id);
                        }
                        break;
                }
            }));
        }
        for (final Future<?> f : futures) {
            f.get();
        }
        final CyclicBarrier barrier = new CyclicBarrier(threads);
        final List<Callable<String>> inspections = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            inspections.add(() -> {
                barrier.await();
                final Thread t = Thread.currentThread();
                return "map entry " + Peek.entryFor(t, mapLocal) + "; stack entry " + Peek.entryFor(t, stackLocal);
            });
        }
        final List<String> seen = new ArrayList<>();
        for (final Future<String> f : pool.invokeAll(inspections)) {
            seen.add(f.get());
        }
        Collections.sort(seen);
        int i = 0;
        while (i < seen.size()) {
            int j = i;
            while (j < seen.size() && seen.get(j).equals(seen.get(i))) {
                j++;
            }
            System.out.println("pool " + kind + ": " + requests + " requests done, " + (j - i) + " of " + threads
                    + " idle pool threads: " + seen.get(i));
            i = j;
        }
        pool.shutdown();
    }

    private static void single(final String name, final Op op) throws Exception {
        final ExecutorService one = Executors.newSingleThreadExecutor();
        final String result = one.submit(() -> {
                    op.run();
                    final Thread t = Thread.currentThread();
                    return "map entry " + Peek.entryFor(t, mapLocal) + "; stack entry "
                            + Peek.entryFor(t, stackLocal);
                })
                .get();
        System.out.println("op " + name + ": " + result);
        one.shutdown();
    }
}
