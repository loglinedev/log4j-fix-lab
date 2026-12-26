package probe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.protobuf.util.JsonFormat;
import io.opentelemetry.proto.logs.v1.LogRecord;
import io.opentelemetry.proto.logs.v1.LogsData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Validate {
    public static void main(String[] args) throws Exception {
        List<String> lines = Files.readAllLines(Path.of(args[0]));
        int ok = 0;
        int number = 0;
        for (String line : lines) {
            number++;
            List<String> problems = new ArrayList<>();
            String summary = "";
            try {
                LogsData.Builder builder = LogsData.newBuilder();
                JsonFormat.parser().merge(line, builder);
                LogRecord record = builder.getResourceLogs(0).getScopeLogs(0).getLogRecords(0);
                JsonObject raw = JsonParser.parseString(line).getAsJsonObject()
                        .getAsJsonArray("resourceLogs").get(0).getAsJsonObject()
                        .getAsJsonArray("scopeLogs").get(0).getAsJsonObject()
                        .getAsJsonArray("logRecords").get(0).getAsJsonObject();
                JsonElement severity = raw.get("severityNumber");
                if (severity == null) {
                    problems.add("no severityNumber");
                } else if (!severity.isJsonPrimitive() || !severity.getAsJsonPrimitive().isNumber()) {
                    problems.add("severityNumber is not an integer");
                }
                String expected = expectedSeverity(record.getSeverityText());
                if (severity != null && !expected.equals(severity.getAsString())) {
                    problems.add("severityNumber " + severity.getAsString() + " but OpenTelemetry defines " + expected + " for " + record.getSeverityText());
                }
                String traceId = text(raw, "traceId");
                String spanId = text(raw, "spanId");
                if (traceId != null && !traceId.matches("[0-9a-fA-F]{32}")) {
                    problems.add("traceId is not 32 hex characters");
                }
                if (spanId != null && !spanId.matches("[0-9a-fA-F]{16}")) {
                    problems.add("spanId is not 16 hex characters");
                }
                long emptyValues = record.getAttributesList().stream().filter(a -> a.getValue().getValueCase() == io.opentelemetry.proto.common.v1.AnyValue.ValueCase.VALUE_NOT_SET).count();
                if (emptyValues > 0) {
                    problems.add(emptyValues + " attributes with no value");
                }
                summary = " sev=" + record.getSeverityText() + " body=" + record.getBody().getStringValue().replace("\n", "\\n")
                        + " attrs=" + record.getAttributesList().stream().map(a -> a.getKey()).toList()
                        + " trace=" + traceId;
            } catch (Exception e) {
                problems.add("not parseable as OTLP LogsData: " + e.getMessage());
            }
            if (problems.isEmpty()) {
                ok++;
            }
            System.out.println("line " + number + (problems.isEmpty() ? " VALID" : " PROBLEMS " + problems) + summary);
        }
        System.out.println("RESULT " + ok + " of " + lines.size() + " lines are complete, valid OTLP log records");
    }

    private static String text(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? null : element.getAsString();
    }

    private static String expectedSeverity(String level) {
        return switch (level) {
            case "TRACE" -> "1";
            case "DEBUG" -> "5";
            case "INFO" -> "9";
            case "WARN" -> "13";
            case "ERROR" -> "17";
            case "FATAL" -> "21";
            default -> "0";
        };
    }
}
