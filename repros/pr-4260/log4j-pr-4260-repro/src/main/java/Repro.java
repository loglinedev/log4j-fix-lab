import org.apache.logging.log4j.core.impl.ExtendedStackTraceElement;
import org.apache.logging.log4j.util.ProcessIdUtil;
import org.apache.logging.log4j.util.StackLocator;
import org.apache.logging.log4j.util.StackLocatorUtil;

public final class Repro {

    public static void main(final String[] args) throws Exception {
        System.out.println("java.specification.version=" + System.getProperty("java.specification.version"));
        show(StackLocator.class);
        show(ProcessIdUtil.class);
        show(Class.forName("org.apache.logging.log4j.util.Base64Util"));
        show(ExtendedStackTraceElement.class);
        resource(ExtendedStackTraceElement.class, "/org/apache/logging/log4j/core/util/internal/UnsafeUtil.class");
        resource(
                ExtendedStackTraceElement.class,
                "/org/apache/logging/log4j/core/jackson/Log4jStackTraceElementDeserializer.class");

        final Class<?> caller = new Probe().callerClass();
        System.out.println("StackLocatorUtil.getCallerClass(2) from Probe.callerClass() = " + caller.getName()
                + (caller == Repro.class ? " PASS" : " FAIL"));
        final StackTraceElement location = Probe.locate();
        System.out.println("StackLocatorUtil.calcLocation(Probe) from Probe.locate() = "
                + (location == null ? "null" : location.getClassName() + "." + location.getMethodName())
                + (location != null && "Repro".equals(location.getClassName()) ? " PASS" : " FAIL"));
        boolean walker = false;
        for (final java.lang.reflect.Field field : StackLocator.class.getDeclaredFields()) {
            walker |= field.getType().getName().equals("java.lang.StackWalker");
        }
        System.out.println("StackLocator has a StackWalker field = " + walker + (walker ? " PASS" : " FAIL"));
        final String pid = ProcessIdUtil.getProcessId();
        final String expected = String.valueOf(ProcessHandle.current().pid());
        System.out.println("ProcessIdUtil.getProcessId() equals ProcessHandle pid = " + pid.equals(expected)
                + (pid.equals(expected) ? " PASS" : " FAIL"));
    }

    private static void show(final Class<?> type) {
        final String entry = entry(String.valueOf(type.getResource(type.getSimpleName() + ".class")));
        final Module module = type.getModule();
        System.out.println(type.getName() + " | module=" + (module.isNamed() ? module.getName() : "unnamed")
                + " | loaded from " + entry + (entry.contains("META-INF/versions/9/") ? " PASS" : " FAIL"));
    }

    private static void resource(final Class<?> anchor, final String path) {
        final String entry = entry(String.valueOf(anchor.getResource(path)));
        System.out.println(path.substring(1) + " | not loaded, resource lookup only | resolves to " + entry
                + (entry.contains("META-INF/versions/9/") ? " PASS" : " FAIL"));
    }

    private static String entry(final String url) {
        final int at = url.indexOf("!/");
        return at >= 0 ? url.substring(at + 2) : url;
    }

    public static final class Probe {
        Class<?> callerClass() {
            return StackLocatorUtil.getCallerClass(2);
        }

        public static StackTraceElement locate() {
            return StackLocatorUtil.calcLocation(Probe.class.getName());
        }
    }
}
