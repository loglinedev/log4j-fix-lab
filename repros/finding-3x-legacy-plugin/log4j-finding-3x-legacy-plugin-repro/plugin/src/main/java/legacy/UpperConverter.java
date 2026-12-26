package legacy;

import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.pattern.ConverterKeys;
import org.apache.logging.log4j.core.pattern.LogEventPatternConverter;
import org.apache.logging.log4j.core.pattern.PatternConverter;

@Plugin(name = "UpperConverter", category = PatternConverter.CATEGORY)
@ConverterKeys({"upmsg"})
public final class UpperConverter extends LogEventPatternConverter {
    private UpperConverter() {
        super("upmsg", "upmsg");
    }

    public static UpperConverter newInstance(final String[] options) {
        return new UpperConverter();
    }

    @Override
    public void format(final LogEvent event, final StringBuilder toAppendTo) {
        toAppendTo.append(event.getMessage().getFormattedMessage().toUpperCase());
    }
}
