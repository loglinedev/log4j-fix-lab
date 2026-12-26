package probe;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class Emit {
    public static void main(String[] args) {
        Logger logger = LogManager.getLogger("probe.Orders");
        logger.trace("plain trace");
        logger.info("order {} for customer {}", 42L, "alice");
        ThreadContext.put("user", "alice");
        ThreadContext.put("tenant.id", "t-7");
        logger.warn("with \"quotes\"\nand a newline");
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(InMemorySpanExporter.create()))
                .build();
        Span span = tracerProvider.get("probe").spanBuilder("checkout").startSpan();
        try (Scope scope = span.makeCurrent()) {
            System.out.println("SPAN trace=" + span.getSpanContext().getTraceId() + " span=" + span.getSpanContext().getSpanId());
            logger.error("payment failed", new IllegalStateException("card declined", new RuntimeException("gateway timeout")));
        }
        span.end();
        ThreadContext.clearAll();
        logger.fatal("last");
        LogManager.shutdown();
    }
}
