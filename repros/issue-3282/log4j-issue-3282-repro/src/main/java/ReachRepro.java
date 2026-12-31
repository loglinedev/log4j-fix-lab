import java.io.BufferedReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;
import javax.script.Invocable;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import javax.script.ScriptException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class ReachRepro {

    public static void main(final String[] args) throws Exception {
        final String setting = args[0];
        final int iterations = Integer.parseInt(args[1]);
        System.setProperty("nashorn.option.class.cache.size", "0");
        final Logger logger = LogManager.getLogger(ReachRepro.class);
        final ScriptEngine engine = new ScriptEngineManager().getEngineByName("javascript");
        final String content = "function test(){" + "throw new Error('error'); " + "}";
        long[] half = null;
        for (int i = 0; i < iterations; i++) {
            try {
                engine.eval(content);
            } catch (ScriptException e) {
                logger.error("eval script exception", e);
            }
            final Invocable in = (Invocable) engine;
            try {
                in.invokeFunction("test");
            } catch (ScriptException e) {
                logger.error("Script execution exception", e);
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(e);
            }
            if (i + 1 == iterations / 2) {
                half = measure();
            }
        }
        final long[] end = measure();
        LogManager.shutdown();
        int events = 0;
        int packaged = 0;
        String sample = "";
        try (BufferedReader reader = Files.newBufferedReader(Paths.get("app.log"), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("Script execution exception")) {
                    events++;
                }
                if (line.contains("[nashorn.jar:")) {
                    packaged++;
                }
                if (line.contains("Recompilation$")) {
                    sample = line.trim();
                }
            }
        }
        System.out.println("setting=" + setting
                + " iterations=" + iterations
                + " events=" + events
                + " linesWithPackaging=" + packaged
                + " appLoaderLocks=" + half[0] + "->" + end[0]
                + " extLoaderLocks=" + half[1] + "->" + end[1]
                + " heapAfterGcKB=" + half[2] + "->" + end[2]
                + " lastGeneratedFrame=[" + sample + "]");
    }

    private static long[] measure() throws Exception {
        final ClassLoader app = ClassLoader.getSystemClassLoader();
        final Field field = ClassLoader.class.getDeclaredField("parallelLockMap");
        field.setAccessible(true);
        final long appLocks = size(field.get(app));
        final long extLocks = app.getParent() == null ? -1 : size(field.get(app.getParent()));
        for (int i = 0; i < 3; i++) {
            System.gc();
        }
        final Runtime runtime = Runtime.getRuntime();
        return new long[] {appLocks, extLocks, (runtime.totalMemory() - runtime.freeMemory()) / 1024};
    }

    private static long size(final Object map) {
        return map == null ? -1 : ((Map<?, ?>) map).size();
    }
}
