import java.util.Arrays;
import java.util.Collections;
import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.ThreadContext;

public class WebApp {

    public static class Value {}

    private static final ThreadLocal<Value> OWN = new ThreadLocal<>();

    public static void run(final String mode) {
        switch (mode) {
            case "none":
                break;
            case "pin-control":
                OWN.set(new Value());
                break;
            case "map-untouched":
                ThreadContext.isEmpty();
                break;
            case "map-put-only":
                ThreadContext.put("requestId", "r-1");
                break;
            case "map-put-remove":
                ThreadContext.put("requestId", "r-1");
                ThreadContext.remove("requestId");
                break;
            case "map-put-remove-read":
                ThreadContext.put("requestId", "r-1");
                ThreadContext.remove("requestId");
                ThreadContext.isEmpty();
                break;
            case "map-put-removeAll":
                ThreadContext.put("requestId", "r-1");
                ThreadContext.put("user", "u-1");
                ThreadContext.removeAll(Arrays.asList("requestId", "user"));
                break;
            case "map-put-clear":
                ThreadContext.put("requestId", "r-1");
                ThreadContext.clearMap();
                break;
            case "map-putAll-empty":
                ThreadContext.putAll(Collections.emptyMap());
                break;
            case "closeable-map":
                try (CloseableThreadContext.Instance ignored = CloseableThreadContext.put("requestId", "r-1")) {
                    ThreadContext.get("requestId");
                }
                break;
            case "stack-push-pop":
                ThreadContext.push("request");
                ThreadContext.pop();
                break;
            case "stack-push-clear":
                ThreadContext.push("request");
                ThreadContext.clearStack();
                break;
            case "stack-push-trim":
                ThreadContext.push("request");
                ThreadContext.trim(0);
                break;
            case "closeable-stack":
                try (CloseableThreadContext.Instance ignored = CloseableThreadContext.push("request")) {
                    ThreadContext.peek();
                }
                break;
            case "stack-peek-only":
                ThreadContext.peek();
                break;
            default:
                throw new IllegalArgumentException(mode);
        }
    }
}
