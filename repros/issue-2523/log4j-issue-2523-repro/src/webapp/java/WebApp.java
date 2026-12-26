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
            case "reporter":
                ThreadContext.put("key", "value");
                try {
                    ThreadContext.get("key");
                } finally {
                    ThreadContext.remove("key");
                }
                break;
            default:
                throw new IllegalArgumentException(mode);
        }
    }
}
