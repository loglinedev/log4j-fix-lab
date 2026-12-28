import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Repro {

    static final class CollidingException extends RuntimeException {
        CollidingException(String message, Throwable cause) {
            super(message, cause);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof CollidingException;
        }

        @Override
        public int hashCode() {
            return 42;
        }
    }

    static class SameMessageException extends Exception {
        SameMessageException(String message) {
            super(message);
        }

        SameMessageException(String message, Throwable cause) {
            super(message, cause);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof SameMessageException
                    && Objects.equals(getMessage(), ((SameMessageException) other).getMessage());
        }

        @Override
        public int hashCode() {
            return Objects.hash(getMessage());
        }
    }

    static class ChangingHashException extends RuntimeException {
        private int calls;

        ChangingHashException(String message) {
            super(message);
        }

        @Override
        public int hashCode() {
            return ++calls;
        }
    }

    static SameMessageException deep(int depth, String message) {
        return depth <= 0 ? new SameMessageException(message) : deep(depth - 1, message);
    }

    static void logReleased() {
        Exception pair = new SameMessageException("Processing failed", deep(3, "Processing failed"));
        Exception chain = new SameMessageException(
                "same", new SameMessageException("same", new IllegalStateException("root-cause-marker")));
        for (String name : new String[] {"pattern-ex", "template"}) {
            Logger logger = LogManager.getLogger(name);
            logger.error("EVENT-equal-pair", pair);
            logger.error("EVENT-equal-chain", chain);
            logger.error("EVENT-changing-hash", new ChangingHashException("changing-hash-marker"));
        }
    }

    static void reportReleased(String outdir) throws Exception {
        for (String name : new String[] {"pattern-ex", "template"}) {
            String text = new String(Files.readAllBytes(Paths.get(outdir, name + ".log")), StandardCharsets.UTF_8);
            verdict(name + "-equal-pair-line-written", text.contains("EVENT-equal-pair"));
            verdict(name + "-equal-chain-root-cause-shown", text.contains("root-cause-marker"));
            verdict(name + "-changing-hash-line-written", text.contains("EVENT-changing-hash"));
        }
    }

    static void verdict(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
    }

    public static void main(String[] args) throws Exception {
        String outdir = System.getProperty("outdir");
        Logger logger = LogManager.getLogger(Repro.class);
        CollidingException colliding =
                new CollidingException("colliding-outer", new CollidingException("colliding-middle", new CollidingException("colliding-inner", null)));
        RuntimeException plain =
                new RuntimeException("plain-outer", new RuntimeException("plain-middle", new RuntimeException("plain-inner")));
        logger.error("colliding-event", colliding);
        logger.error("plain-event", plain);
        logReleased();
        LogManager.shutdown();
        List<String> json = Files.readAllLines(Paths.get(outdir, "events.json"), StandardCharsets.UTF_8);
        String text = new String(Files.readAllBytes(Paths.get(outdir, "events.txt")), StandardCharsets.UTF_8);
        report("json-colliding-chain", find(json, "colliding-event"), "colliding-");
        report("json-plain-chain-control", find(json, "plain-event"), "plain-");
        report("pattern-xEx-colliding-chain", text, "colliding-");
        reportReleased(outdir);
    }

    static String find(List<String> lines, String marker) {
        for (String line : lines) {
            if (line.contains("\"message\":\"" + marker + "\"")) {
                return line;
            }
        }
        return "";
    }

    static void report(String name, String rendered, String prefix) {
        StringBuilder seen = new StringBuilder();
        for (String level : new String[] {"outer", "middle", "inner"}) {
            if (rendered.contains(prefix + level)) {
                seen.append(seen.length() == 0 ? "" : ",").append(level);
            }
        }
        boolean complete = seen.toString().equals("outer,middle,inner");
        System.out.println((complete ? "PASS " : "FAIL ") + name + " levels-rendered=" + seen);
    }
}
