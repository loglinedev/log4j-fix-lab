package probe;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;

@State(org.openjdk.jmh.annotations.Scope.Thread)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class TraceBench {

    @Param({"none", "mdc", "provider"})
    public String route;

    private Logger logger;

    private Span span;

    private Scope scope;

    @Setup
    public void setUp() {
        System.setProperty("log4j2.configurationFile", Routes.config(route));
        span = Routes.startSpan();
        scope = Routes.enter(route, span);
        logger = LogManager.getLogger("probe.TraceBench");
    }

    @TearDown
    public void tearDown() {
        scope.close();
        span.end();
        LogManager.shutdown();
    }

    @Benchmark
    public void log() {
        logger.info("order {} for customer {}", "A-42", "alice");
    }
}
