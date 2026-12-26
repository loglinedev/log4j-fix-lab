package probe;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.Core;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.AppenderControl;
import org.apache.logging.log4j.core.impl.MutableLogEvent;
import org.apache.logging.log4j.core.config.AppenderRef;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginConfiguration;
import org.apache.logging.log4j.core.config.plugins.PluginElement;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;

@Plugin(name = "RequestBuffer", category = Core.CATEGORY_NAME, elementType = Appender.ELEMENT_TYPE, printObject = true)
public final class RequestBufferAppender extends AbstractAppender {

    private static final ThreadLocal<Ring> BUFFER = ThreadLocal.withInitial(Ring::new);

    private final Configuration configuration;
    private final AppenderRef ref;
    private final Level flushLevel;
    private final int capacity;
    private AppenderControl control;

    private RequestBufferAppender(
            final String name,
            final Filter filter,
            final Configuration configuration,
            final AppenderRef ref,
            final Level flushLevel,
            final int capacity) {
        super(name, filter, null, true, Property.EMPTY_ARRAY);
        this.configuration = configuration;
        this.ref = ref;
        this.flushLevel = flushLevel;
        this.capacity = capacity;
    }

    @PluginFactory
    public static RequestBufferAppender createAppender(
            @PluginAttribute("name") final String name,
            @PluginAttribute(value = "flushLevel", defaultString = "WARN") final Level flushLevel,
            @PluginAttribute(value = "capacity", defaultInt = 256) final int capacity,
            @PluginElement("AppenderRef") final AppenderRef ref,
            @PluginElement("Filter") final Filter filter,
            @PluginConfiguration final Configuration configuration) {
        return new RequestBufferAppender(name, filter, configuration, ref, flushLevel, capacity);
    }

    public static void endRequest() {
        BUFFER.get().reset();
    }

    @Override
    public void start() {
        final Appender appender = configuration.getAppender(ref.getRef());
        control = new AppenderControl(appender, null, null);
        super.start();
    }

    @Override
    public void append(final LogEvent event) {
        final Ring ring = BUFFER.get();
        if (event.getLevel().isMoreSpecificThan(flushLevel)) {
            ring.drainTo(control);
            control.callAppender(event);
            return;
        }
        ring.add(event, capacity);
    }

    private static final class Ring {
        private MutableLogEvent[] slots = new MutableLogEvent[16];
        private int head;
        private int size;

        void add(final LogEvent event, final int capacity) {
            if (size == slots.length && slots.length < capacity) {
                final MutableLogEvent[] grown = new MutableLogEvent[Math.min(capacity, slots.length * 2)];
                for (int i = 0; i < size; i++) {
                    grown[i] = slots[(head + i) % slots.length];
                }
                slots = grown;
                head = 0;
            }
            final int index;
            if (size == slots.length) {
                index = head;
                head = (head + 1) % slots.length;
            } else {
                index = (head + size) % slots.length;
                size++;
            }
            MutableLogEvent slot = slots[index];
            if (slot == null) {
                slot = new MutableLogEvent();
                slots[index] = slot;
            } else {
                slot.clear();
            }
            slot.initFrom(event);
        }

        void drainTo(final AppenderControl control) {
            for (int i = 0; i < size; i++) {
                control.callAppender(slots[(head + i) % slots.length]);
            }
            reset();
        }

        void reset() {
            head = 0;
            size = 0;
        }
    }
}
