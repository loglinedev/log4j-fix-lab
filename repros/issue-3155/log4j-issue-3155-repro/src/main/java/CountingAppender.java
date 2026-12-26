import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

public final class CountingAppender extends AbstractAppender {
    private final AtomicInteger events = new AtomicInteger();

    public CountingAppender(final String name) {
        super(name, null, null, true, Property.EMPTY_ARRAY);
    }

    @Override
    public void append(final LogEvent event) {
        events.incrementAndGet();
    }

    public int events() {
        return events.get();
    }
}
