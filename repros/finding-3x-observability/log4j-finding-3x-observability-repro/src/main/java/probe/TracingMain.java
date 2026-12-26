package probe;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.otel.bridge.EventPublishingContextWrapper;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.micrometer.tracing.otel.bridge.Slf4JEventListener;
import io.opentelemetry.context.ContextStorage;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SpanProcessor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class TracingMain {
    public static void main(String[] args) {
        Slf4JEventListener listener = new Slf4JEventListener();
        OtelTracer.EventPublisher publisher = listener::onEvent;
        ContextStorage.addWrapper(new EventPublishingContextWrapper(publisher));
        OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
                .setTracerProvider(SdkTracerProvider.builder().addSpanProcessor(io.opentelemetry.sdk.trace.export.SimpleSpanProcessor.create(io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter.create())).build())
                .build();
        Tracer tracer = new OtelTracer(sdk.getTracer("probe"), new OtelCurrentTraceContext(), publisher);
        Logger logger = LogManager.getLogger(TracingMain.class);
        System.out.println("CORE=" + org.apache.logging.log4j.core.LoggerContext.class.getPackage().getImplementationVersion());
        ThreadContext.put("user", "alice");
        Span span = tracer.nextSpan().name("s").start();
        try (Tracer.SpanInScope scope = tracer.withSpan(span)) {
            System.out.println("SPAN trace=" + span.context().traceId());
            logger.error("in span", new IllegalStateException("x"));
        }
        span.end();
        logger.info("after span");
    }
}
