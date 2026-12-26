package probe;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.util.TraceContextProviderService;

final class Routes {

    private Routes() {}

    static Span startSpan() {
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(InMemorySpanExporter.create()))
                .build();
        return tracerProvider.get("probe").spanBuilder("request").startSpan();
    }

    static Scope enter(String route, Span span) {
        Scope scope = span.makeCurrent();
        if ("mdc".equals(route)) {
            ThreadContext.put("trace_id", span.getSpanContext().getTraceId());
            ThreadContext.put("span_id", span.getSpanContext().getSpanId());
            ThreadContext.put("trace_flags", span.getSpanContext().getTraceFlags().asHex());
        }
        if ("provider".equals(route)) {
            TraceContextProviderService.setActiveProvider(new SpanTraceContextProvider());
        }
        return scope;
    }

    static String config(String route) {
        return switch (route) {
            case "none" -> "cfg/none.xml";
            case "provider" -> "cfg/fields.xml";
            default -> "cfg/context.xml";
        };
    }
}
