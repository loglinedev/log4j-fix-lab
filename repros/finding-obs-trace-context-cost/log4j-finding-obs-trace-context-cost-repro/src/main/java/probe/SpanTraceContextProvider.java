package probe;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import org.apache.logging.log4j.spi.TraceContextProvider;

public final class SpanTraceContextProvider implements TraceContextProvider {

    @Override
    public String getTraceId() {
        final SpanContext context = Span.current().getSpanContext();
        return context.isValid() ? context.getTraceId() : null;
    }

    @Override
    public String getSpanId() {
        final SpanContext context = Span.current().getSpanContext();
        return context.isValid() ? context.getSpanId() : null;
    }

    @Override
    public String getTraceFlags() {
        final SpanContext context = Span.current().getSpanContext();
        return context.isValid() ? context.getTraceFlags().asHex() : null;
    }
}
