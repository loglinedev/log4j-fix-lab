package probe;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class EcsMain {
    public static void main(String[] args) {
        Logger logger = LogManager.getLogger(EcsMain.class);
        ThreadContext.put("user", "alice");
        ThreadContext.put("trace_id", "0af7651916cd43dd8448eb211c80319c");
        ThreadContext.put("span_id", "b7ad6b7169203331");
        ThreadContext.put("trace.id", "0af7651916cd43dd8448eb211c80319c");
        ThreadContext.put("message", "spoofed");
        logger.info("hello");
        logger.error("boom", new IllegalStateException("x"));
    }
}
