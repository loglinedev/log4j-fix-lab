import java.util.Map;
import java.util.concurrent.StructuredTaskScope;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Scoped {
    public static void main(String[] args) throws Exception {
        Logger logger = LogManager.getLogger(Scoped.class);
        ThreadContext.put("req", "threadcontext-parent");
        logger.info("A parent, ThreadContext only");
        try (var scope = StructuredTaskScope.open()) {
            scope.fork(() -> {
                logger.info("B forked subtask, ThreadContext only");
                return null;
            });
            scope.join();
        }
        ThreadContext.clearMap();
        ScopedValue.where(ScopedProvider.CTX, Map.of("req", "scopedvalue-parent")).call(() -> {
            logger.info("C parent, ScopedValue provider");
            try (var scope = StructuredTaskScope.open()) {
                scope.fork(() -> {
                    logger.info("D forked subtask, ScopedValue provider");
                    return null;
                });
                scope.join();
            }
            return null;
        });
        LogManager.shutdown();
    }
}
