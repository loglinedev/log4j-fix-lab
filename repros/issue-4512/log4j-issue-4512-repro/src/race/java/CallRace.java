import java.util.concurrent.atomic.*;
import org.apache.log4j.*;
import org.apache.log4j.spi.LoggingEvent;

public class CallRace {
    public static void main(String[] args) throws Exception {
        long ms = Long.parseLong(args[0]);
        final Logger log = Logger.getLogger("issue4512.call");
        final Appender a = new AppenderSkeleton() {
            protected void append(LoggingEvent e) {}
            public void close() {}
            public boolean requiresLayout() { return false; }
        };
        a.setName("A");
        final LoggingEvent ev = new LoggingEvent(Category.class.getName(), log, Level.INFO, "m", null);
        final AtomicBoolean stop = new AtomicBoolean();
        final AtomicLong npe = new AtomicLong(), calls = new AtomicLong();
        final AtomicReference<Throwable> first = new AtomicReference<>();
        Thread caller = new Thread(() -> {
            while (!stop.get()) {
                try { log.callAppenders(ev); } catch (NullPointerException e) { npe.incrementAndGet(); first.compareAndSet(null, e); }
                calls.incrementAndGet();
            }
        });
        Thread remover = new Thread(() -> {
            while (!stop.get()) { log.addAppender(a); log.removeAllAppenders(); }
        });
        caller.start(); remover.start();
        Thread.sleep(ms); stop.set(true); caller.join(); remover.join();
        System.out.println("callAppenders: " + npe.get() + " NPE in " + calls.get() + " calls");
        if (first.get() != null) { StackTraceElement t = first.get().getStackTrace()[0]; System.out.println("top frame: " + t); }
    }
}
