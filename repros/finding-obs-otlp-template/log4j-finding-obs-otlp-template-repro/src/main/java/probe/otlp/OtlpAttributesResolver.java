package probe.otlp;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.layout.template.json.resolver.EventResolver;
import org.apache.logging.log4j.layout.template.json.util.JsonWriter;
import org.apache.logging.log4j.util.TriConsumer;

public final class OtlpAttributesResolver implements EventResolver {

    private static final TriConsumer<String, Object, State> ENTRY_WRITER = (key, value, state) -> {
        if (value == null || "trace_id".equals(key) || "span_id".equals(key) || "trace_flags".equals(key)) {
            return;
        }
        state.write(key, String.valueOf(value));
    };

    static String getName() {
        return "otlpAttributes";
    }

    @Override
    public void resolve(final LogEvent event, final JsonWriter jsonWriter) {
        final State state = new State(jsonWriter);
        jsonWriter.writeArrayStart();
        state.write("thread.name", event.getThreadName());
        event.getContextData().forEach(ENTRY_WRITER, state);
        final Throwable thrown = event.getThrown();
        if (thrown != null) {
            state.write("exception.type", thrown.getClass().getName());
            if (thrown.getMessage() != null) {
                state.write("exception.message", thrown.getMessage());
            }
            final StringWriter stackTrace = new StringWriter();
            thrown.printStackTrace(new PrintWriter(stackTrace));
            state.write("exception.stacktrace", stackTrace.toString());
        }
        jsonWriter.writeArrayEnd();
    }

    private static final class State {

        private final JsonWriter jsonWriter;

        private boolean first = true;

        private State(final JsonWriter jsonWriter) {
            this.jsonWriter = jsonWriter;
        }

        private void write(final String key, final String value) {
            if (!first) {
                jsonWriter.writeSeparator();
            }
            first = false;
            jsonWriter.writeObjectStart();
            jsonWriter.writeObjectKey("key");
            jsonWriter.writeString(key);
            jsonWriter.writeSeparator();
            jsonWriter.writeObjectKey("value");
            jsonWriter.writeObjectStart();
            jsonWriter.writeObjectKey("stringValue");
            jsonWriter.writeString(value);
            jsonWriter.writeObjectEnd();
            jsonWriter.writeObjectEnd();
        }
    }
}
