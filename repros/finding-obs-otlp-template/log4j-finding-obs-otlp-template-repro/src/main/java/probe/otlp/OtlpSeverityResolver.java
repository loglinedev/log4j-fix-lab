package probe.otlp;

import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.layout.template.json.resolver.EventResolver;
import org.apache.logging.log4j.layout.template.json.util.JsonWriter;
import org.apache.logging.log4j.spi.StandardLevel;

public final class OtlpSeverityResolver implements EventResolver {

    static String getName() {
        return "otlpSeverity";
    }

    @Override
    public void resolve(final LogEvent event, final JsonWriter jsonWriter) {
        jsonWriter.writeNumber(severityNumber(event.getLevel().intLevel()));
    }

    private static int severityNumber(final int intLevel) {
        if (intLevel <= StandardLevel.FATAL.intLevel()) {
            return 21;
        }
        if (intLevel <= StandardLevel.ERROR.intLevel()) {
            return 17;
        }
        if (intLevel <= StandardLevel.WARN.intLevel()) {
            return 13;
        }
        if (intLevel <= StandardLevel.INFO.intLevel()) {
            return 9;
        }
        if (intLevel <= StandardLevel.DEBUG.intLevel()) {
            return 5;
        }
        return 1;
    }
}
