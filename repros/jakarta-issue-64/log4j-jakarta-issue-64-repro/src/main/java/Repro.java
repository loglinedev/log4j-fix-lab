import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.web.Log4jServletContainerInitializer;
import org.apache.logging.log4j.web.Log4jServletContextListener;
import org.apache.logging.log4j.web.Log4jShutdownOnContextDestroyedListener;

public class Repro {

    static final List<String> listeners = new ArrayList<>();

    static ServletContext context(final String autoShutdownDisabled) {
        final Map<String, Object> attributes = new HashMap<>();
        return (ServletContext) Proxy.newProxyInstance(
                Repro.class.getClassLoader(), new Class<?>[] {ServletContext.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getInitParameter":
                            return "isLog4jAutoShutdownDisabled".equals(args[0]) ? autoShutdownDisabled : null;
                        case "getMajorVersion":
                        case "getEffectiveMajorVersion":
                            return 5;
                        case "getServletContextName":
                            return "repro";
                        case "getClassLoader":
                            return Repro.class.getClassLoader();
                        case "getAttribute":
                            return attributes.get(args[0]);
                        case "setAttribute":
                            attributes.put((String) args[0], args[1]);
                            return null;
                        case "addListener":
                            listeners.add(args[0] instanceof Class
                                    ? ((Class<?>) args[0]).getSimpleName()
                                    : args[0].getClass().getSimpleName());
                            return null;
                        case "addFilter":
                            return Proxy.newProxyInstance(
                                    Repro.class.getClassLoader(),
                                    new Class<?>[] {jakarta.servlet.FilterRegistration.Dynamic.class},
                                    (p, m, a) -> null);
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "ServletContext[repro]";
                        default:
                            final Class<?> type = method.getReturnType();
                            if (type == boolean.class) {
                                return false;
                            }
                            if (type == int.class) {
                                return 0;
                            }
                            return null;
                    }
                });
    }

    static void run(final String value) throws Exception {
        System.out.println("== isLog4jAutoShutdownDisabled=" + value);
        listeners.clear();
        final ServletContext context = context(value);
        new Log4jServletContainerInitializer().onStartup(null, context);
        System.out.println("A. listeners registered by Log4jServletContainerInitializer: " + listeners);
        try {
            new Log4jServletContextListener().contextInitialized(new ServletContextEvent(context));
            System.out.println("B. Log4jServletContextListener.contextInitialized: no exception");
        } catch (final IllegalStateException e) {
            System.out.println("B. Log4jServletContextListener.contextInitialized: IllegalStateException: " + e.getMessage());
        }
        try {
            final Log4jShutdownOnContextDestroyedListener listener = new Log4jShutdownOnContextDestroyedListener();
            listener.contextInitialized(new ServletContextEvent(context));
            System.out.println("C. Log4jShutdownOnContextDestroyedListener.contextInitialized: no exception");
            listener.contextDestroyed(new ServletContextEvent(context));
            System.out.println("C. Log4jShutdownOnContextDestroyedListener.contextDestroyed: no exception");
        } catch (final IllegalStateException e) {
            System.out.println("C. Log4jShutdownOnContextDestroyedListener: IllegalStateException: " + e.getMessage());
        }
    }

    public static void main(final String[] args) throws Exception {
        try {
            run("true");
            run(null);
        } catch (final InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }
}
