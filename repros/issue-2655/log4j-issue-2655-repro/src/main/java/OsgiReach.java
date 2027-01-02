import java.io.File;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.CountDownLatch;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;
import org.osgi.framework.startlevel.FrameworkStartLevel;

public class OsgiReach {

    private static final int BUNDLE_START_LEVEL = 4;

    public static void main(final String[] args) throws Exception {
        final String storage = args[0];
        final String apiStart = args[1];
        final String providerStart = args[2];
        final String call = args[3];
        final int timeoutSeconds = Integer.parseInt(args[4]);
        final String raise = args[5];
        final String apiJar = args[6];
        final String clientJar = args[7];
        final List<String> providerJars = new ArrayList<>();
        for (int i = 8; i < args.length; i++) {
            providerJars.add(args[i]);
        }

        final Thread watchdog = new Thread(() -> watch(timeoutSeconds), "repro-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();

        final Map<String, String> config = new HashMap<>();
        config.put(Constants.FRAMEWORK_STORAGE, storage);
        config.put(Constants.FRAMEWORK_STORAGE_CLEAN, Constants.FRAMEWORK_STORAGE_CLEAN_ONFIRSTINIT);
        config.put("repro.call", call);
        if ("startlevel".equals(raise)) {
            config.put(Constants.FRAMEWORK_BEGINNING_STARTLEVEL, "1");
        }
        final FrameworkFactory factory =
                ServiceLoader.load(FrameworkFactory.class).iterator().next();
        final Framework framework = factory.newFramework(config);
        framework.init();
        final BundleContext context = framework.getBundleContext();
        System.out.println("FRAMEWORK " + context.getProperty(Constants.FRAMEWORK_VENDOR) + " "
                + framework.getSymbolicName() + " " + framework.getVersion());

        if ("startlevel".equals(raise)) {
            framework.adapt(FrameworkStartLevel.class).setInitialBundleStartLevel(BUNDLE_START_LEVEL);
        }
        final Bundle api = install(context, apiJar);
        mark(api, apiStart);
        for (final String providerJar : providerJars) {
            mark(install(context, providerJar), providerStart);
        }
        final Bundle client = install(context, clientJar);
        mark(client, "eager");

        framework.start();
        if ("startlevel".equals(raise)) {
            final CountDownLatch reached = new CountDownLatch(1);
            framework.adapt(FrameworkStartLevel.class).setStartLevel(BUNDLE_START_LEVEL, event -> reached.countDown());
            reached.await();
        }
        System.out.println("FRAMEWORK started, state=" + framework.getState() + ", start level="
                + framework.adapt(FrameworkStartLevel.class).getStartLevel());
        printOwners("LOCK-OWNER after framework start");
        for (final Bundle bundle : context.getBundles()) {
            System.out.println("BUNDLE " + bundle.getSymbolicName() + " " + bundle.getVersion() + " state="
                    + state(bundle.getState()));
        }

        if ("main".equals(call)) {
            final Collection<ServiceReference<Runnable>> references =
                    context.getServiceReferences(Runnable.class, "(repro=client)");
            if (references.isEmpty()) {
                System.out.println("RESULT no-client-service");
                System.out.flush();
                Runtime.getRuntime().halt(4);
            }
            context.getService(references.iterator().next()).run();
        }
        System.out.println("RESULT returned");
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }

    private static Bundle install(final BundleContext context, final String jar) throws Exception {
        return context.installBundle(new File(jar).toURI().toString());
    }

    private static void mark(final Bundle bundle, final String mode) throws Exception {
        if (bundle.getHeaders().get(Constants.FRAGMENT_HOST) != null) {
            return;
        }
        if ("eager".equals(mode)) {
            bundle.start();
        } else if ("lazy".equals(mode)) {
            bundle.start(Bundle.START_ACTIVATION_POLICY);
        }
    }

    private static String state(final int state) {
        switch (state) {
            case Bundle.INSTALLED:
                return "INSTALLED";
            case Bundle.RESOLVED:
                return "RESOLVED";
            case Bundle.STARTING:
                return "STARTING";
            case Bundle.ACTIVE:
                return "ACTIVE";
            case Bundle.STOPPING:
                return "STOPPING";
            default:
                return Integer.toString(state);
        }
    }

    private static void watch(final int timeoutSeconds) {
        try {
            Thread.sleep(timeoutSeconds * 1000L);
        } catch (final InterruptedException e) {
            return;
        }
        System.out.println("RESULT not-returned after " + timeoutSeconds + " s");
        for (final ThreadInfo info : ManagementFactory.getThreadMXBean().dumpAllThreads(true, true)) {
            boolean log4j = false;
            for (final StackTraceElement element : info.getStackTrace()) {
                if (element.getClassName().startsWith("org.apache.logging.log4j")) {
                    log4j = true;
                    break;
                }
            }
            if (!log4j) {
                continue;
            }
            System.out.println("THREAD [" + info.getThreadName() + "] state=" + info.getThreadState() + " waitingOn="
                    + info.getLockName() + " lockOwner=[" + info.getLockOwnerName() + "]");
            for (final StackTraceElement element : info.getStackTrace()) {
                System.out.println("    at " + element);
            }
        }
        printOwners("LOCK-OWNER at timeout");
        System.out.flush();
        Runtime.getRuntime().halt(3);
    }

    private static void printOwners(final String label) {
        boolean any = false;
        for (final ThreadInfo info : ManagementFactory.getThreadMXBean().dumpAllThreads(true, true)) {
            for (final LockInfo lock : info.getLockedSynchronizers()) {
                if (lock.getClassName().startsWith("java.util.concurrent.locks.ReentrantLock")) {
                    any = true;
                    System.out.println(label + " [" + info.getThreadName() + "] state=" + info.getThreadState()
                            + " holds=" + lock);
                }
            }
        }
        if (!any) {
            System.out.println(label + " none");
        }
    }
}
