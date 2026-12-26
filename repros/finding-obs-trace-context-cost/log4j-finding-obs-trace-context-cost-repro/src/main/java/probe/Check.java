package probe;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Check {
    public static void main(String[] args) throws Exception {
        String route = args[0];
        System.setProperty("log4j2.configurationFile", Routes.config(route));
        Span span = Routes.startSpan();
        String line;
        try (Scope scope = Routes.enter(route, span)) {
            Logger logger = LogManager.getLogger("probe.Check");
            logger.info("hello");
            LogManager.shutdown();
            line = Files.readAllLines(Path.of(System.getProperty("probe.file"))).get(0);
        }
        String traceId = span.getSpanContext().getTraceId();
        String spanId = span.getSpanContext().getSpanId();
        boolean present = line.contains(traceId) && line.contains(spanId);
        System.out.println("CHECK route=" + route + " logger=" + LogManager.getContext(false).getClass().getSimpleName()
                + " ids_in_output=" + present + " line=[" + line + "] span=" + traceId + "/" + spanId);
    }
}
