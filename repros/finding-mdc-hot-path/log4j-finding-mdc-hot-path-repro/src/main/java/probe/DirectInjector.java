package probe;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;
import java.util.function.BiConsumer;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.ContextDataInjector;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.impl.ContextDataFactory;
import org.apache.logging.log4j.core.impl.ThreadContextDataProvider;
import org.apache.logging.log4j.core.util.ContextDataProvider;
import org.apache.logging.log4j.spi.DefaultThreadContextMap;
import org.apache.logging.log4j.spi.ReadOnlyThreadContextMap;
import org.apache.logging.log4j.util.ReadOnlyStringMap;
import org.apache.logging.log4j.util.StringMap;
import org.apache.logging.log4j.util.TriConsumer;

public final class DirectInjector implements ContextDataInjector {
    private static final class Sink implements BiConsumer<String, String> {
        private StringMap target;

        @Override
        public void accept(final String key, final String value) {
            target.putValue(key, value);
        }
    }

    private static final TriConsumer<String, Object, StringMap> PUT = (key, value, target) ->
            target.putValue(key, value);
    private static final ThreadLocal<Sink> SINK = ThreadLocal.withInitial(Sink::new);
    private final List<ContextDataProvider> extra = new ArrayList<>();

    public DirectInjector() {
        for (final ContextDataProvider provider :
                ServiceLoader.load(ContextDataProvider.class, DirectInjector.class.getClassLoader())) {
            if (!(provider instanceof ThreadContextDataProvider)) {
                extra.add(provider);
            }
        }
    }

    @Override
    public StringMap injectContextData(final List<Property> properties, final StringMap reusable) {
        final StringMap target =
                reusable == null || reusable.isFrozen() ? ContextDataFactory.createContextData() : reusable;
        if (properties != null) {
            for (int i = 0; i < properties.size(); i++) {
                target.putValue(properties.get(i).getName(), properties.get(i).getValue());
            }
        }
        final Sink sink = SINK.get();
        sink.target = target;
        final ReadOnlyThreadContextMap map = ThreadContext.getThreadContextMap();
        if (map == null || map instanceof DefaultThreadContextMap) {
            ThreadContext.getImmutableContext().forEach(sink);
        } else {
            map.getReadOnlyContextData().forEach(PUT, target);
        }
        for (int i = 0; i < extra.size(); i++) {
            extra.get(i).supplyContextData().forEach(sink);
        }
        sink.target = null;
        return target;
    }

    @Override
    public ReadOnlyStringMap rawContextData() {
        final ReadOnlyThreadContextMap map = ThreadContext.getThreadContextMap();
        if (map != null) {
            return map.getReadOnlyContextData();
        }
        final StringMap copy = ContextDataFactory.createContextData();
        ThreadContext.getImmutableContext().forEach(copy::putValue);
        return copy;
    }

    public Object getValue(final String key) {
        final String value = ThreadContext.get(key);
        if (value != null) {
            return value;
        }
        for (int i = 0; i < extra.size(); i++) {
            final Object other = extra.get(i).supplyContextData().get(key);
            if (other != null) {
                return other;
            }
        }
        return null;
    }
}
