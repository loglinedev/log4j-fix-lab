package org.apache.logging.log4j.core.async;

import com.lmax.disruptor.AlertException;
import com.lmax.disruptor.Sequence;
import com.lmax.disruptor.SequenceBarrier;
import com.lmax.disruptor.TimeoutException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class Repro4009 {

    public static void main(String[] args) throws Exception {
        int seconds = Integer.parseInt(args[0]);
        int producers = Integer.parseInt(args[1]);
        directStrategy(seconds, producers);
        asyncLoggers(seconds, producers);
    }

    static void directStrategy(int seconds, int producers) throws Exception {
        final TimeoutBlockingWaitStrategy ws = new TimeoutBlockingWaitStrategy(100, TimeUnit.MILLISECONDS);
        final Sequence cursor = new Sequence(-1);
        final AtomicLong consumed = new AtomicLong();
        final AtomicLong timeouts = new AtomicLong();
        final SequenceBarrier barrier = new NoopBarrier();
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        Thread consumer = new Thread(() -> {
            long next = 0;
            while (System.nanoTime() < end) {
                try {
                    ws.waitFor(next, cursor, cursor, barrier);
                    next++;
                    consumed.incrementAndGet();
                } catch (TimeoutException e) {
                    timeouts.incrementAndGet();
                } catch (AlertException | InterruptedException e) {
                    return;
                }
            }
        }, "consumer");
        consumer.setDaemon(true);
        consumer.start();
        Thread[] ps = new Thread[producers];
        for (int i = 0; i < producers; i++) {
            ps[i] = new Thread(() -> {
                while (System.nanoTime() < end) {
                    cursor.incrementAndGet();
                    ws.signalAllWhenBlocking();
                    if ((cursor.get() & 1023) == 0) {
                        try {
                            Thread.sleep(0, 100_000);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            }, "producer-" + i);
            ps[i].setDaemon(true);
            ps[i].start();
        }
        watch("direct", end, consumed);
        System.out.println("direct: published=" + (cursor.get() + 1) + " consumed=" + consumed.get() + " timeouts=" + timeouts.get());
    }

    static void asyncLoggers(int seconds, int producers) throws Exception {
        final Logger logger = LogManager.getLogger("repro");
        final AtomicLong logged = new AtomicLong();
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        for (int i = 0; i < producers; i++) {
            Thread t = new Thread(() -> {
                long n = 0;
                while (System.nanoTime() < end) {
                    logger.info("message {}", n++);
                    logged.incrementAndGet();
                    if ((n % 64) == 0) {
                        try {
                            Thread.sleep(1);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
            }, "app-" + i);
            t.setDaemon(true);
            t.start();
        }
        watch("asyncLoggers " + logger.getClass().getName(), end, logged);
        System.out.println("asyncLoggers: logged=" + logged.get());
    }

    static void watch(String name, long end, AtomicLong progress) throws Exception {
        ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        long last = -1;
        int stalls = 0;
        while (System.nanoTime() < end) {
            Thread.sleep(1000);
            long[] dl = mx.findMonitorDeadlockedThreads();
            if (dl != null) {
                System.out.println(name + ": DEADLOCK " + dl.length + " threads");
                dump(mx);
                System.exit(2);
            }
            long p = progress.get();
            if (p == last && ++stalls >= 5) {
                System.out.println(name + ": NO PROGRESS for 5 s at " + p);
                dump(mx);
                System.exit(3);
            }
            if (p != last) stalls = 0;
            last = p;
        }
        System.out.println(name + ": no deadlock, progress=" + progress.get());
    }

    static void dump(ThreadMXBean mx) {
        for (java.lang.management.ThreadInfo ti : mx.dumpAllThreads(true, true)) {
            System.out.print(ti);
        }
    }

    static final class NoopBarrier implements SequenceBarrier {
        public long waitFor(long sequence) { throw new UnsupportedOperationException(); }
        public long getCursor() { return 0; }
        public boolean isAlerted() { return false; }
        public void alert() {}
        public void clearAlert() {}
        public void checkAlert() {}
    }
}
