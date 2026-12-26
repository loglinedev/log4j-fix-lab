package probe;

import io.opentelemetry.instrumentation.log4j.appender.v2_17.OpenTelemetryAppender;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.SimpleLogRecordProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemoryLogRecordExporter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

public class OtelAppenderMain {
    public static void main(String[] args) {
        InMemoryLogRecordExporter exporter = InMemoryLogRecordExporter.create();
        OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
                .setLoggerProvider(SdkLoggerProvider.builder()
                        .addLogRecordProcessor(SimpleLogRecordProcessor.create(exporter))
                        .build())
                .build();
        Logger logger = LogManager.getLogger(OtelAppenderMain.class);
        System.out.println("CORE=" + org.apache.logging.log4j.core.LoggerContext.class.getPackage().getImplementationVersion()
                + " ctx=" + LogManager.getContext(false).getClass().getName());
        try {
            OpenTelemetryAppender.install(sdk);
            System.out.println("INSTALL=ok");
        } catch (Throwable t) {
            System.out.println("INSTALL=FAILED " + t);
        }
        ThreadContext.put("user", "alice");
        io.opentelemetry.sdk.trace.SdkTracerProvider tp = io.opentelemetry.sdk.trace.SdkTracerProvider.builder().addSpanProcessor(io.opentelemetry.sdk.trace.export.SimpleSpanProcessor.create(io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter.create())).build();
        io.opentelemetry.api.trace.Span span = tp.get("probe").spanBuilder("s").startSpan();
        try (io.opentelemetry.context.Scope scope = span.makeCurrent()) {
            System.out.println("SPAN trace=" + span.getSpanContext().getTraceId());
            logger.error("boom", new IllegalStateException("x"));
            logger.info(org.apache.logging.log4j.MarkerManager.getMarker("AUDIT"), new org.apache.logging.log4j.message.StringMapMessage().with("k", "v").with("message", "mapmsg"));
        }
        span.end();
        try { Thread.sleep(1500); } catch (InterruptedException e) { }
        System.out.println("EXPORTED=" + exporter.getFinishedLogRecordItems().size());
        exporter.getFinishedLogRecordItems().forEach(r -> System.out.println("REC sev=" + r.getSeverity() + " body=" + r.getBodyValue() + " attrs=" + r.getAttributes().asMap().keySet().stream().map(Object::toString).sorted().toList() + " trace=" + r.getSpanContext().getTraceId()));
    }
}
