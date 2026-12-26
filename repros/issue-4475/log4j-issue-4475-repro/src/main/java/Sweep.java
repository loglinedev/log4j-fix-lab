import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.plugins.PluginAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginBuilderAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginBuilderFactory;
import org.apache.logging.log4j.core.config.plugins.PluginElement;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;
import org.apache.logging.log4j.core.config.plugins.PluginValue;
import org.apache.logging.log4j.core.config.plugins.processor.PluginCache;
import org.apache.logging.log4j.core.config.plugins.processor.PluginEntry;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

public final class Sweep {

    private static final String XS = "http://www.w3.org/2001/XMLSchema";
    private static final String DAT = "META-INF/org/apache/logging/log4j/core/config/plugins/Log4j2Plugins.dat";

    private static final class Runtime {
        String path = "none";
        final Map<String, String> attributes = new TreeMap<>();
        final Map<String, String> elements = new TreeMap<>();
        String error;
    }

    private static final class SchemaType {
        final TreeSet<String> attributes = new TreeSet<>();
        final TreeSet<String> children = new TreeSet<>();
    }

    public static void main(final String[] args) throws Exception {
        final Map<String, Map<String, SchemaType>> schemas = new LinkedHashMap<>();
        for (final String arg : args) {
            final int eq = arg.indexOf('=');
            schemas.put(arg.substring(0, eq), readSchema(new File(arg.substring(eq + 1))));
        }
        final PluginCache cache = new PluginCache();
        cache.loadCacheFiles(Sweep.class.getClassLoader().getResources(DAT));
        final Map<String, String> plugins = new TreeMap<>();
        for (final Map<String, PluginEntry> category : cache.getAllCategories().values()) {
            for (final PluginEntry entry : category.values()) {
                plugins.merge(entry.getClassName(), entry.getCategory() + ":" + entry.getName(), (a, b) -> a.contains(b) ? a : a + "," + b);
            }
        }
        System.out.println("runtime: log4j-core " + LoggerContext.class.getPackage().getImplementationVersion()
                + ", plugin classes in Log4j2Plugins.dat: " + plugins.size());
        for (final Map.Entry<String, Map<String, SchemaType>> schema : schemas.entrySet()) {
            System.out.println("schema " + schema.getKey() + ": " + schema.getValue().size() + " complexTypes");
        }
        System.out.println();

        final Map<String, int[]> totals = new LinkedHashMap<>();
        final Map<String, TreeMap<String, Integer>> missingByJavaType = new LinkedHashMap<>();
        for (final String label : schemas.keySet()) {
            totals.put(label, new int[6]);
            missingByJavaType.put(label, new TreeMap<>());
        }
        int checked = 0;
        int withConfig = 0;
        int unloadable = 0;
        final int[] paths = new int[3];
        for (final Map.Entry<String, String> plugin : plugins.entrySet()) {
            final Runtime runtime = inspect(plugin.getKey());
            checked++;
            if (runtime.error != null) {
                unloadable++;
                System.out.println("NOT LOADED " + plugin.getKey() + " [" + plugin.getValue() + "]: " + runtime.error);
                continue;
            }
            paths["builder".equals(runtime.path) ? 0 : "factory".equals(runtime.path) ? 1 : 2]++;
            if (runtime.attributes.isEmpty() && runtime.elements.isEmpty()) {
                continue;
            }
            withConfig++;
            final String typeName = canonical(plugin.getKey());
            final StringBuilder line = new StringBuilder();
            boolean hit = false;
            for (final Map.Entry<String, Map<String, SchemaType>> schema : schemas.entrySet()) {
                final int[] total = totals.get(schema.getKey());
                final SchemaType type = schema.getValue().get(typeName);
                if (type == null) {
                    total[0]++;
                    line.append("\n    ").append(schema.getKey()).append(": type not in schema");
                    continue;
                }
                total[1]++;
                final List<String> missing = new ArrayList<>();
                for (final Map.Entry<String, String> attribute : runtime.attributes.entrySet()) {
                    if (!containsIgnoreCase(type.attributes, attribute.getKey())) {
                        missing.add(attribute.getKey() + ":" + attribute.getValue());
                        missingByJavaType.get(schema.getKey()).merge(attribute.getValue(), 1, Integer::sum);
                    }
                }
                final List<String> extra = new ArrayList<>();
                for (final String attribute : type.attributes) {
                    if (!containsIgnoreCase(runtime.attributes.keySet(), attribute)) {
                        extra.add(attribute);
                    }
                }
                final List<String> missingElements = new ArrayList<>();
                for (final Map.Entry<String, String> element : runtime.elements.entrySet()) {
                    if (!type.children.contains(element.getValue())) {
                        missingElements.add(element.getKey() + ":" + element.getValue());
                    }
                }
                total[2] += missing.size();
                total[3] += extra.size();
                total[4] += missingElements.size();
                if (!missing.isEmpty() || !extra.isEmpty() || !missingElements.isEmpty()) {
                    total[5]++;
                    hit = true;
                    line.append("\n    ").append(schema.getKey()).append(":");
                    if (!missing.isEmpty()) {
                        line.append(" attributes missing from schema ").append(missing);
                    }
                    if (!extra.isEmpty()) {
                        line.append(" attributes only in schema ").append(extra);
                    }
                    if (!missingElements.isEmpty()) {
                        line.append(" elements missing from schema ").append(missingElements);
                    }
                } else {
                    line.append("\n    ").append(schema.getKey()).append(": same");
                }
            }
            final boolean named = typeName.contains("LoggerConfig");
            if (hit || named) {
                System.out.println((hit ? "HIT  " : "SAME ") + typeName + " [" + plugin.getValue() + "] via " + runtime.path
                        + ", runtime attributes " + runtime.attributes.keySet() + ", runtime elements "
                        + runtime.elements.keySet() + line);
            }
        }
        System.out.println();
        System.out.println(checked + " of " + plugins.size() + " plugin classes checked; " + unloadable + " not loaded; "
                + paths[0] + " configured through a builder, " + paths[1] + " through a factory method, " + paths[2]
                + " through neither; " + withConfig + " declare at least one attribute or element");
        for (final Map.Entry<String, int[]> total : totals.entrySet()) {
            final int[] t = total.getValue();
            System.out.println("schema " + total.getKey() + ": " + t[1] + " of " + withConfig + " types present, " + t[0]
                    + " absent; classes that differ " + t[5] + "; attributes missing from schema " + t[2]
                    + ", attributes only in schema " + t[3] + ", elements missing from schema " + t[4]);
            System.out.println("    missing attributes by Java type: " + missingByJavaType.get(total.getKey()));
        }
    }

    private static boolean containsIgnoreCase(final Iterable<String> names, final String name) {
        for (final String candidate : names) {
            if (candidate.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static String canonical(final String className) {
        return className.replace('$', '.');
    }

    private static Runtime inspect(final String className) {
        final Runtime runtime = new Runtime();
        try {
            final Class<?> clazz = Class.forName(className, false, Sweep.class.getClassLoader());
            Method builderFactory = null;
            Method factory = null;
            for (final Method method : clazz.getDeclaredMethods()) {
                if (!Modifier.isStatic(method.getModifiers())) {
                    continue;
                }
                if (method.isAnnotationPresent(PluginBuilderFactory.class)) {
                    builderFactory = method;
                } else if (method.isAnnotationPresent(PluginFactory.class)) {
                    factory = method;
                }
            }
            if (builderFactory != null) {
                runtime.path = "builder";
                Class<?> builder = builderFactory.getReturnType();
                if (builder.isInterface() || Modifier.isAbstract(builder.getModifiers())) {
                    for (final Class<?> nested : clazz.getDeclaredClasses()) {
                        if (builder.isAssignableFrom(nested) && !Modifier.isAbstract(nested.getModifiers())) {
                            builder = nested;
                        }
                    }
                }
                for (Class<?> c = builder; c != null && c != Object.class; c = c.getSuperclass()) {
                    for (final Field field : c.getDeclaredFields()) {
                        record(runtime, field, field.getName(), field.getGenericType());
                    }
                }
            } else if (factory != null) {
                runtime.path = "factory";
                final Annotation[][] annotations = factory.getParameterAnnotations();
                final Type[] types = factory.getGenericParameterTypes();
                for (int i = 0; i < types.length; i++) {
                    final Annotation[] parameter = annotations[i];
                    record(
                            runtime,
                            new AnnotatedElement() {
                                @Override
                                public <T extends Annotation> T getAnnotation(final Class<T> type) {
                                    for (final Annotation annotation : parameter) {
                                        if (type.isInstance(annotation)) {
                                            return type.cast(annotation);
                                        }
                                    }
                                    return null;
                                }

                                @Override
                                public Annotation[] getAnnotations() {
                                    return parameter;
                                }

                                @Override
                                public Annotation[] getDeclaredAnnotations() {
                                    return parameter;
                                }
                            },
                            "arg" + i,
                            types[i]);
                }
            }
        } catch (final Throwable t) {
            runtime.error = t.toString();
        }
        return runtime;
    }

    private static void record(final Runtime runtime, final AnnotatedElement element, final String fallback, final Type type) {
        final PluginBuilderAttribute builderAttribute = element.getAnnotation(PluginBuilderAttribute.class);
        final PluginAttribute attribute = element.getAnnotation(PluginAttribute.class);
        final PluginElement pluginElement = element.getAnnotation(PluginElement.class);
        if (builderAttribute != null) {
            runtime.attributes.put(builderAttribute.value().isEmpty() ? fallback : builderAttribute.value(), name(type));
        } else if (attribute != null) {
            runtime.attributes.put(attribute.value(), name(type));
        } else if (pluginElement != null) {
            runtime.elements.put(pluginElement.value(), name(component(type)));
        } else if (element.getAnnotation(PluginValue.class) != null) {
            runtime.attributes.put(element.getAnnotation(PluginValue.class).value(), name(type));
        }
    }

    private static Type component(final Type type) {
        if (type instanceof Class && ((Class<?>) type).isArray()) {
            return ((Class<?>) type).getComponentType();
        }
        if (type instanceof GenericArrayType) {
            return ((GenericArrayType) type).getGenericComponentType();
        }
        if (type instanceof ParameterizedType) {
            final ParameterizedType parameterized = (ParameterizedType) type;
            final Class<?> raw = (Class<?>) parameterized.getRawType();
            if (Iterable.class.isAssignableFrom(raw) && parameterized.getActualTypeArguments().length == 1) {
                return component(parameterized.getActualTypeArguments()[0]);
            }
            return raw;
        }
        if (type instanceof WildcardType) {
            return component(((WildcardType) type).getUpperBounds()[0]);
        }
        return type;
    }

    private static String name(final Type type) {
        if (type instanceof Class) {
            final Class<?> clazz = (Class<?>) type;
            return clazz.getCanonicalName() == null ? clazz.getName() : clazz.getCanonicalName();
        }
        if (type instanceof ParameterizedType) {
            return name(((ParameterizedType) type).getRawType());
        }
        return type.getTypeName().toLowerCase(Locale.ROOT).equals(type.getTypeName()) ? type.getTypeName() : type.toString();
    }

    private static Map<String, SchemaType> readSchema(final File file) throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        final Element root = factory.newDocumentBuilder().parse(file).getDocumentElement();
        final Map<String, SchemaType> types = new TreeMap<>();
        final NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            final Node node = children.item(i);
            if (node instanceof Element && XS.equals(node.getNamespaceURI()) && "complexType".equals(node.getLocalName())) {
                final SchemaType type = new SchemaType();
                final Element complexType = (Element) node;
                final NodeList attributes = complexType.getElementsByTagNameNS(XS, "attribute");
                for (int j = 0; j < attributes.getLength(); j++) {
                    type.attributes.add(((Element) attributes.item(j)).getAttribute("name"));
                }
                for (final String tag : new String[] {"element", "group"}) {
                    final NodeList nodes = complexType.getElementsByTagNameNS(XS, tag);
                    for (int j = 0; j < nodes.getLength(); j++) {
                        final Element child = (Element) nodes.item(j);
                        final String reference = child.hasAttribute("ref") ? child.getAttribute("ref") : child.getAttribute("type");
                        type.children.add(reference.substring(reference.indexOf(':') + 1));
                    }
                }
                types.put(complexType.getAttribute("name"), type);
            }
        }
        return types;
    }
}
