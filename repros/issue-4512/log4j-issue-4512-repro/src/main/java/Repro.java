import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.log4j.Appender;
import org.apache.log4j.AppenderSkeleton;
import org.apache.log4j.Category;
import org.apache.log4j.Level;
import org.apache.log4j.LogManager;
import org.apache.log4j.Logger;
import org.apache.log4j.spi.HierarchyEventListener;
import org.apache.log4j.spi.LoggingEvent;

public class Repro {

    static final long HOOK_WAIT_MS = 1500;

    static class CountingAppender extends AppenderSkeleton {
        final AtomicLong events = new AtomicLong();
        volatile Runnable hook;

        CountingAppender(final String name) {
            setName(name);
        }

        @Override
        protected void append(final LoggingEvent event) {
            events.incrementAndGet();
            final Runnable h = hook;
            if (h != null) {
                h.run();
            }
        }

        @Override
        public void close() {}

        @Override
        public boolean requiresLayout() {
            return false;
        }
    }

    static class ProbeAppender extends CountingAppender {
        volatile Runnable equalsHook;

        ProbeAppender(final String name) {
            super(name);
        }

        @Override
        public boolean equals(final Object o) {
            final Runnable h = equalsHook;
            if (h != null) {
                equalsHook = null;
                h.run();
            }
            return this == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    public static void main(final String[] args) throws Exception {
        final String mode = args[0];
        System.out.println("log4j-core on the classpath: " + corePresent() + " · Category from "
                + Category.class.getProtectionDomain().getCodeSource().getLocation().getPath().replaceAll(".*/", "")
                + " · java " + System.getProperty("java.version") + " " + System.getProperty("java.vm.info"));
        if ("sketch".equals(mode)) {
            race(false, Long.parseLong(args[1]), Long.parseLong(args[2]));
        } else if ("stress".equals(mode)) {
            race(true, Long.parseLong(args[1]), Long.parseLong(args[2]));
        } else if ("seq".equals(mode)) {
            sequential();
        } else if ("det".equals(mode)) {
            monitorNotShared();
            removeAppenderNpe();
            lostAppender();
        } else {
            throw new IllegalArgumentException(mode);
        }
        System.out.flush();
        System.exit(0);
    }

    static boolean corePresent() {
        try {
            Class.forName("org.apache.logging.log4j.core.LoggerContext");
            return true;
        } catch (final Throwable t) {
            return false;
        }
    }

    static String describe(final Throwable t) {
        final StringBuilder sb = new StringBuilder(t.getClass().getName());
        final StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(2, st.length); i++) {
            sb.append(" at ").append(st[i]);
        }
        return sb.toString();
    }

    static void race(final boolean direct, final long millis, final long cap) throws Exception {
        final Logger log = Logger.getLogger(direct ? "repro.stress" : "repro.sketch");
        log.setLevel(Level.INFO);
        final CountingAppender appender = new CountingAppender("A");
        final LoggingEvent event = new LoggingEvent(Repro.class.getName(), log, Level.INFO, "m", null);
        final AtomicBoolean stop = new AtomicBoolean();
        final AtomicLong calls = new AtomicLong();
        final AtomicLong cycles = new AtomicLong();
        final Map<String, Long> failures = new TreeMap<>();
        final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        final Thread logging = new Thread(() -> {
            long n = 0;
            while (n < cap && !stop.get() && System.nanoTime() < deadline) {
                n++;
                try {
                    if (direct) {
                        log.callAppenders(event);
                    } else {
                        log.info("m");
                    }
                } catch (final Throwable t) {
                    synchronized (failures) {
                        failures.merge(describe(t), 1L, Long::sum);
                    }
                }
            }
            calls.set(n);
            stop.set(true);
        });
        final Thread removing = new Thread(() -> {
            long n = 0;
            while (!stop.get() && System.nanoTime() < deadline) {
                n++;
                try {
                    log.addAppender(appender);
                    log.removeAllAppenders();
                } catch (final Throwable t) {
                    synchronized (failures) {
                        failures.merge("remover: " + describe(t), 1L, Long::sum);
                    }
                }
            }
            cycles.set(n);
            stop.set(true);
        });
        logging.setDaemon(true);
        removing.setDaemon(true);
        logging.start();
        removing.start();
        logging.join(millis + 5000);
        removing.join(5000);
        long thrown = 0;
        synchronized (failures) {
            for (final long v : failures.values()) {
                thrown += v;
            }
            System.out.println((direct ? "callAppenders(event)" : "log.info(\"m\")") + " calls: " + calls.get()
                    + " · addAppender+removeAllAppenders cycles: " + cycles.get()
                    + " · events the appender received: " + appender.events.get()
                    + " · calls that threw: " + thrown);
            for (final Map.Entry<String, Long> e : failures.entrySet()) {
                System.out.println("  " + e.getValue() + " x " + e.getKey());
            }
        }
    }

    static void sequential() {
        final Logger log = Logger.getLogger("repro.seq");
        final CountingAppender appender = new CountingAppender("A");
        log.addAppender(appender);
        System.out.println("S after addAppender(A): getAppender(\"A\") found: " + (log.getAppender("A") != null)
                + " · isAttached(A): " + log.isAttached(appender));
        log.removeAllAppenders();
        System.out.println("S after removeAllAppenders(): getAppender(\"A\") found: " + (log.getAppender("A") != null)
                + " · isAttached(A): " + log.isAttached(appender) + " · getAllAppenders() has elements: "
                + log.getAllAppenders().hasMoreElements());
    }

    static void monitorNotShared() throws Exception {
        final Logger log = Logger.getLogger("repro.det.monitor");
        log.setLevel(Level.INFO);
        final CountingAppender appender = new CountingAppender("A");
        log.addAppender(appender);
        final CountDownLatch inAppend = new CountDownLatch(1);
        final CountDownLatch removerDone = new CountDownLatch(1);
        final AtomicBoolean doneInsideAppend = new AtomicBoolean();
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        appender.hook = () -> {
            appender.hook = null;
            inAppend.countDown();
            try {
                doneInsideAppend.set(removerDone.await(HOOK_WAIT_MS, TimeUnit.MILLISECONDS));
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        final Thread remover = new Thread(() -> {
            try {
                if (inAppend.await(5, TimeUnit.SECONDS)) {
                    log.removeAllAppenders();
                }
            } catch (final Throwable t) {
                thrown.set(t);
            } finally {
                removerDone.countDown();
            }
        });
        remover.setDaemon(true);
        remover.start();
        try {
            log.callAppenders(new LoggingEvent(Repro.class.getName(), log, Level.INFO, "m", null));
        } catch (final Throwable t) {
            thrown.set(t);
        }
        remover.join(5000);
        System.out.println("D1 callAppenders is inside Appender.doAppend, a second thread calls removeAllAppenders():");
        System.out.println("   appender reached: " + (appender.events.get() == 1)
                + " · removeAllAppenders() returned while callAppenders was still inside doAppend: "
                + doneInsideAppend.get() + (thrown.get() == null ? "" : " · threw " + describe(thrown.get())));
    }

    static void removeAppenderNpe() throws Exception {
        final Logger log = Logger.getLogger("repro.det.remove");
        final CountingAppender attached = new CountingAppender("A");
        final ProbeAppender probe = new ProbeAppender("P");
        log.addAppender(attached);
        final CountDownLatch inEquals = new CountDownLatch(1);
        final CountDownLatch removerDone = new CountDownLatch(1);
        final AtomicBoolean hookFired = new AtomicBoolean();
        final AtomicBoolean doneInsideHook = new AtomicBoolean();
        probe.equalsHook = () -> {
            hookFired.set(true);
            inEquals.countDown();
            try {
                doneInsideHook.set(removerDone.await(HOOK_WAIT_MS, TimeUnit.MILLISECONDS));
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        final Thread remover = new Thread(() -> {
            try {
                if (inEquals.await(3, TimeUnit.SECONDS)) {
                    log.removeAllAppenders();
                }
            } catch (final Throwable ignored) {
                return;
            } finally {
                removerDone.countDown();
            }
        });
        remover.setDaemon(true);
        remover.start();
        String result = "no exception";
        try {
            log.removeAppender(probe);
        } catch (final Throwable t) {
            result = describe(t);
        }
        inEquals.countDown();
        remover.join(5000);
        System.out.println("D2 removeAppender(Appender) is between its null check and its second read of aai, a second thread calls removeAllAppenders():");
        System.out.println("   hook between the two reads fired: " + hookFired.get()
                + " · removeAllAppenders() returned inside the hook: " + doneInsideHook.get() + " · result: " + result);
    }

    static void lostAppender() throws Exception {
        final Logger log = Logger.getLogger("repro.det.lost");
        final CountingAppender first = new CountingAppender("A");
        final CountingAppender second = new CountingAppender("B");
        log.addAppender(first);
        final CountDownLatch inEvent = new CountDownLatch(1);
        final CountDownLatch adderDone = new CountDownLatch(1);
        final AtomicBoolean hookFired = new AtomicBoolean();
        final AtomicBoolean addedInsideHook = new AtomicBoolean();
        final AtomicBoolean armed = new AtomicBoolean(true);
        final HierarchyEventListener listener = new HierarchyEventListener() {
            @Override
            public void addAppenderEvent(final Category cat, final Appender appender) {}

            @Override
            public void removeAppenderEvent(final Category cat, final Appender appender) {
                if (cat == log && armed.compareAndSet(true, false)) {
                    hookFired.set(true);
                    inEvent.countDown();
                    try {
                        addedInsideHook.set(adderDone.await(HOOK_WAIT_MS, TimeUnit.MILLISECONDS));
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        };
        LogManager.getLoggerRepository().addHierarchyEventListener(listener);
        final Thread adder = new Thread(() -> {
            try {
                if (inEvent.await(3, TimeUnit.SECONDS)) {
                    log.addAppender(second);
                }
            } catch (final Throwable ignored) {
                return;
            } finally {
                adderDone.countDown();
            }
        });
        adder.setDaemon(true);
        adder.start();
        String result = "no exception";
        try {
            log.removeAllAppenders();
        } catch (final Throwable t) {
            result = describe(t);
        }
        inEvent.countDown();
        adder.join(5000);
        System.out.println("D3 removeAllAppenders() is firing its remove event, a second thread calls addAppender(B):");
        System.out.println("   remove-event hook fired: " + hookFired.get() + " · addAppender(B) returned inside the hook: "
                + addedInsideHook.get() + " · B attached when both threads are done: " + (log.getAppender("B") != null)
                + " · removeAllAppenders: " + result);
    }
}
