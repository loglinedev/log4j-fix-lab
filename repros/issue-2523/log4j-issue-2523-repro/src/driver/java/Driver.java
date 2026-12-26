import java.io.File;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Driver {

    private static volatile Thread poolThread;

    public static void main(final String[] args) throws Exception {
        final String mode = args[0];
        final ExecutorService pool = Executors.newSingleThreadExecutor();
        pool.submit(() -> {
                    poolThread = Thread.currentThread();
                })
                .get();
        final WeakReference<ClassLoader> ref = runApp(pool, mode, args[1], args[2]);
        int tries = 0;
        final int max = 30;
        while (ref.get() != null && tries < max) {
            tries++;
            System.gc();
            final byte[][] junk = new byte[64][];
            for (int i = 0; i < junk.length; i++) {
                junk[i] = new byte[64 * 1024];
            }
            Thread.sleep(100);
        }
        final String verdict =
                ref.get() == null ? "collected after " + tries + " GC" : "still reachable after " + max + " GC";
        System.out.println("classloader " + mode + ": pool thread alive=" + poolThread.isAlive() + ", child loader "
                + verdict);
        pool.shutdown();
    }

    private static WeakReference<ClassLoader> runApp(
            final ExecutorService pool, final String mode, final String apiJar, final String webappDir)
            throws Exception {
        final String[] jars = apiJar.split(File.pathSeparator);
        final URL[] urls = new URL[jars.length + 1];
        for (int i = 0; i < jars.length; i++) {
            urls[i] = new File(jars[i]).toURI().toURL();
        }
        urls[jars.length] = new File(webappDir).toURI().toURL();
        final URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader());
        pool.submit(() -> {
                    final Class<?> app = Class.forName("WebApp", true, loader);
                    app.getMethod("run", String.class).invoke(null, mode);
                    return null;
                })
                .get();
        final List<String> hits = Peek.loadedBy(poolThread, loader);
        if (hits.isEmpty()) {
            System.out.println("classloader " + mode + ": no entry of the pool thread has a child-loaded key or value");
        }
        for (final String hit : hits) {
            System.out.println("classloader " + mode + ": " + hit);
        }
        loader.close();
        return new WeakReference<>(loader);
    }
}
