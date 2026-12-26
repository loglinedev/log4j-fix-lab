package probe;

import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class OtelAgentMain {
    public static void main(String[] args) throws Exception {
        Logger logger = LogManager.getLogger(OtelAgentMain.class);
        System.out.println("CORE=" + org.apache.logging.log4j.core.LoggerContext.class.getPackage().getImplementationVersion());
        ThreadContext.put("user", "alice");
        Span span = GlobalOpenTelemetry.getTracer("probe").spanBuilder("s").startSpan();
        try (Scope scope = span.makeCurrent()) {
            System.out.println("SPAN trace=" + span.getSpanContext().getTraceId());
            logger.error("boom", new IllegalStateException("x"));
        }
        span.end();
        Thread.sleep(1500);
    }
}
