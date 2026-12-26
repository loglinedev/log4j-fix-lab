package repro;

import java.util.ArrayList;
import java.util.List;
import org.apache.log4j.AppenderSkeleton;
import org.apache.log4j.spi.LoggingEvent;

public class CountingAppender extends AppenderSkeleton {

    static final List<CountingAppender> INSTANCES = new ArrayList<CountingAppender>();

    int events;

    public CountingAppender() {
        synchronized (INSTANCES) {
            INSTANCES.add(this);
        }
    }

    @Override
    protected void append(final LoggingEvent event) {
        synchronized (INSTANCES) {
            events++;
        }
    }

    @Override
    public void close() {}

    @Override
    public boolean requiresLayout() {
        return false;
    }
}
