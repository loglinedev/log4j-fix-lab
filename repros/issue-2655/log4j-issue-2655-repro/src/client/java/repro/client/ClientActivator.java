package repro.client;

import java.util.Hashtable;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

public class ClientActivator implements BundleActivator {

    static void log() {
        final String thread = Thread.currentThread().getName();
        System.out.println("CLIENT calling LogManager.getLogger on thread [" + thread + "]");
        final Logger logger = LogManager.getLogger("repro.client");
        logger.error("event from thread [{}]", thread);
        System.out.println("CLIENT returned, logger=" + logger.getClass().getName() + ", factory="
                + LogManager.getFactory().getClass().getName());
    }

    @Override
    public void start(final BundleContext context) {
        if ("activator".equals(context.getProperty("repro.call"))) {
            log();
        }
        final Hashtable<String, Object> properties = new Hashtable<>();
        properties.put("repro", "client");
        context.registerService(Runnable.class, ClientActivator::log, properties);
    }

    @Override
    public void stop(final BundleContext context) {}
}
