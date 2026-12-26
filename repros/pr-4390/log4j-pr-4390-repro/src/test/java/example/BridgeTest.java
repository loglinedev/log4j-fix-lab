package example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class BridgeTest {

    @Test
    void slf4jCallsReachLog4jCore() throws Exception {
        assertEquals(
                "org.apache.logging.slf4j.Log4jLoggerFactory",
                LoggerFactory.getILoggerFactory().getClass().getName());
        ForeignApiUser.greet("workout");
        final List<String> lines = Files.readAllLines(Paths.get("target/bridge.log"));
        System.out.println("written by Log4j Core: " + lines);
        assertTrue(lines.contains("INFO example.ForeignApiUser hello workout"));
    }
}
