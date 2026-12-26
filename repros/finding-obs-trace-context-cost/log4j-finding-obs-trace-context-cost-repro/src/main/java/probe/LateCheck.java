package probe;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.util.TraceContextProviderService;

public class LateCheck {
    public static void main(String[] args) throws Exception {
        System.setProperty("log4j2.configurationFile", "cfg/fields.xml");
        Logger logger = LogManager.getLogger("probe.LateCheck");
        Span span = Routes.startSpan();
        try (Scope scope = span.makeCurrent()) {
            logger.info("before registration");
            TraceContextProviderService.setActiveProvider(new SpanTraceContextProvider());
            logger.info("after registration");
        }
        LogManager.shutdown();
        List<String> lines = Files.readAllLines(Path.of(System.getProperty("probe.file")));
        String traceId = span.getSpanContext().getTraceId();
        System.out.println("LATE logger=" + LogManager.getContext(false).getClass().getSimpleName()
                + " before=" + lines.get(0).contains(traceId) + " after=" + lines.get(1).contains(traceId)
                + " lines=" + lines);
    }
}
