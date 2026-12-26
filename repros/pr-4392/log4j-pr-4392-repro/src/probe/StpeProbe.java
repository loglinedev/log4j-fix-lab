import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class StpeProbe {
    public static void main(final String[] args) throws Exception {
        System.out.println("java.version=" + System.getProperty("java.version"));
        probe("merged: core 0, keepAlive 1000 ms, allowCoreThreadTimeOut", 0, true, true);
        probe("allowCoreThreadTimeOut line deleted", 0, true, false);
        probe("setKeepAliveTime line deleted", 0, false, true);
        probe("both lines deleted", 0, false, false);
        probe("first commit: core 1, keepAlive 1000 ms, allowCoreThreadTimeOut", 1, true, true);
        probe("before the PR: core 1 only", 1, false, false);
    }

    private static void probe(final String name, final int core, final boolean keepAlive, final boolean allow)
            throws Exception {
        final ScheduledThreadPoolExecutor executor;
        try {
            executor = new ScheduledThreadPoolExecutor(core);
            System.out.println("== " + name + " (default keepAlive " + executor.getKeepAliveTime(TimeUnit.MILLISECONDS)
                    + " ms)");
            if (keepAlive) {
                executor.setKeepAliveTime(1000, TimeUnit.MILLISECONDS);
            }
            if (allow) {
                executor.allowCoreThreadTimeOut(true);
            }
        } catch (final RuntimeException e) {
            System.out.println("   constructor threw " + e);
            return;
        }
        final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        final AtomicReference<Thread> worker = new AtomicReference<>();
        final CountDownLatch ran = new CountDownLatch(1);
        final long start = System.nanoTime();
        executor.schedule(
                () -> {
                    worker.set(Thread.currentThread());
                    ran.countDown();
                },
                3000,
                TimeUnit.MILLISECONDS);
        Thread.sleep(2500);
        long cpuMillis = 0;
        for (final long id : threads.getAllThreadIds()) {
            final java.lang.management.ThreadInfo info = threads.getThreadInfo(id);
            if (info != null && info.getThreadName().startsWith("pool-")) {
                cpuMillis += threads.getThreadCpuTime(id) / 1_000_000;
            }
        }
        System.out.println("   pool size while a 3 s delayed task waits=" + executor.getPoolSize()
                + ", worker CPU in the first 2.5 s=" + cpuMillis + " ms");
        System.out.println("   delayed task ran=" + ran.await(5, TimeUnit.SECONDS) + " after "
                + (System.nanoTime() - start) / 1_000_000 + " ms");
        final long idleStart = System.nanoTime();
        worker.get().join(4000);
        System.out.println("   worker alive 4 s after the task=" + worker.get().isAlive() + " (ended after "
                + (System.nanoTime() - idleStart) / 1_000_000 + " ms)");
        executor.shutdownNow();
    }
}
