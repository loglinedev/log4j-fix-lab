package bench;

import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;

@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class LogBench {

    @Param({"file-pattern", "file-json", "async-file-pattern"})
    public String config;

    private Logger logger;
    private final Exception exception = new IllegalStateException("boom");

    @Setup
    public void setup() {
        final String location = "cfg/" + config + ".xml";
        System.setProperty("log4j2.configurationFile", location);
        System.setProperty("log4j.configuration.location", location);
        logger = LogManager.getLogger(LogBench.class);
        ThreadContext.put("requestId", "r-1");
        logger.info("warm-up");
    }

    @TearDown
    public void tearDown() {
        LogManager.shutdown();
    }

    @Benchmark
    public void parameterized() {
        logger.info("order {} for customer {} took {} ms", 42L, "alice", 17);
    }

    @Benchmark
    public void withException() {
        logger.error("request failed", exception);
    }
}
