import java.io.File;
import java.io.PrintWriter;
import java.util.List;
import java.util.concurrent.Callable;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.layout.template.json.JsonTemplateLayout;
import org.apache.logging.log4j.layout.template.json.util.JsonReader;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusLogger;

public class Repro {

    public static void main(final String[] args) throws Exception {
        final boolean quick = args.length > 0 && "quick".equals(args[0]);
        System.out.println("java " + System.getProperty("java.version") + " " + System.getProperty("os.arch")
                + ", log4j-layout-template-json "
                + JsonReader.class.getPackage().getImplementationVersion() + ", mode " + (quick ? "quick" : "full"));
        final int[] depths = quick ? new int[] {128, 129} : new int[] {128, 129, 1000, 5000, 100000};
        for (final int depth : depths) {
            final String arrays = nested("[", "]", depth);
            final String objects = nested("{\"key\":", "}", depth);
            System.out.println("reader   arrays  depth " + depth + " -> " + inThread(() -> read(arrays)));
            System.out.println("reader   objects depth " + depth + " -> " + inThread(() -> read(objects)));
        }
        for (final int depth : depths) {
            final String template = "{\"deep\":" + nested("[", "]", depth - 1) + "}";
            System.out.println("template total   depth " + depth + " -> " + inThread(() -> template(template)));
        }
        final int[] configDepths = quick ? new int[] {129} : new int[] {128, 129, 100000};
        for (final int depth : configDepths) {
            System.out.println("config   total   depth " + depth + " -> " + inThread(() -> config(depth)));
        }
        final StringBuilder siblings = new StringBuilder("[");
        for (int i = 0; i < 1000; i++) {
            siblings.append(i == 0 ? "" : ",").append("[{\"key\":[]}]");
        }
        final String siblingsJson = siblings.append(']').toString();
        System.out.println("reader   1000 sibling containers, depth 4 -> " + inThread(() -> read(siblingsJson)));
        if (!quick) {
            for (final int depth : new int[] {128, 129, 100000}) {
                System.out.println("writer   nested List depth " + depth + " -> " + inThread(() -> write(depth)));
            }
            System.out.println("jdk      nested List depth 100000 toString -> "
                    + inThread(() -> "length " + nestedList(100000).toString().length()));
        }
    }

    static Object nestedList(final int depth) {
        Object value = "leaf";
        for (int i = 0; i < depth; i++) {
            value = java.util.Collections.singletonList(value);
        }
        return value;
    }

    static String write(final int depth) {
        final org.apache.logging.log4j.layout.template.json.util.JsonWriter writer =
                org.apache.logging.log4j.layout.template.json.util.JsonWriter.newBuilder()
                        .setMaxStringLength(1000)
                        .setTruncatedStringSuffix("...")
                        .build();
        writer.writeValue(nestedList(depth));
        return "written, " + writer.getStringBuilder().length() + " chars";
    }

    static String nested(final String open, final String close, final int depth) {
        final StringBuilder json = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            json.append(open);
        }
        json.append("null");
        for (int i = 0; i < depth; i++) {
            json.append(close);
        }
        return json.toString();
    }

    static String read(final String json) {
        final Object value = JsonReader.read(json);
        return "parsed, top-level " + value.getClass().getSimpleName();
    }

    static String template(final String template) {
        final JsonTemplateLayout layout = JsonTemplateLayout.newBuilder()
                .setConfiguration(new DefaultConfiguration())
                .setEventTemplate(template)
                .build();
        return "layout built: " + (layout != null);
    }

    static String config(final int depth) throws Exception {
        final File file = new File("target/deep-config-" + depth + ".xml");
        try (PrintWriter writer = new PrintWriter(file, "UTF-8")) {
            writer.println("<Configuration status='ERROR'><Appenders>");
            writer.println("<Console name='PLAIN'><PatternLayout pattern='PLAIN appender printed: %m%n'/></Console>");
            writer.println("<Console name='DEEP'><JsonTemplateLayout eventTemplate='{\"message\":{\"$resolver\":\"message\","
                    + "\"stringified\":true},\"deep\":" + nested("[", "]", depth - 1) + "}'/></Console>");
            writer.println("</Appenders><Loggers><Root level='INFO'>");
            writer.println("<AppenderRef ref='PLAIN'/><AppenderRef ref='DEEP'/></Root></Loggers></Configuration>");
        }
        final List<StatusData> status = new java.util.concurrent.CopyOnWriteArrayList<>();
        final org.apache.logging.log4j.status.StatusListener listener = new org.apache.logging.log4j.status.StatusListener() {
            @Override
            public void log(final StatusData data) {
                status.add(data);
            }

            @Override
            public Level getStatusLevel() {
                return Level.ERROR;
            }

            @Override
            public void close() {}
        };
        StatusLogger.getLogger().registerListener(listener);
        final LoggerContext context =
                Configurator.initialize("repro-" + depth, null, file.toURI().toString());
        try {
            context.getLogger("repro").info("hello at depth {}", depth);
            final boolean deepAppender = context.getConfiguration().getAppender("DEEP") != null;
            int errors = 0;
            String first = "";
            for (final StatusData data : status) {
                if (data.getLevel().isMoreSpecificThan(Level.ERROR)) {
                    if (errors++ == 0) {
                        first = cut(data.getMessage().getFormattedMessage())
                                + (data.getThrowable() == null ? "" : " / " + describe(data.getThrowable()));
                    }
                }
            }
            return "context started, DEEP appender present: " + deepAppender + ", status errors: " + errors
                    + (errors == 0 ? "" : ", first: " + first);
        } finally {
            Configurator.shutdown(context);
            StatusLogger.getLogger().removeListener(listener);
        }
    }

    static String inThread(final Callable<String> body) throws InterruptedException {
        final String[] result = new String[1];
        final Thread thread = new Thread(() -> {
            try {
                result[0] = body.call();
            } catch (final Throwable error) {
                result[0] = describe(error);
            }
        });
        thread.start();
        thread.join();
        return result[0];
    }

    static String describe(final Throwable error) {
        Throwable root = error;
        int guard = 0;
        while (root.getCause() != null && guard++ < 20) {
            root = root.getCause();
        }
        final String top = error.getClass().getSimpleName() + ": " + cut(error.getMessage());
        return root == error ? top : top + " / root cause " + root.getClass().getSimpleName() + ": " + cut(root.getMessage());
    }

    static String cut(final String text) {
        if (text == null) {
            return "null";
        }
        final String line = text.replace('\n', ' ');
        return line.length() <= 90 ? line : line.substring(0, 90) + "...(" + line.length() + " chars)";
    }
}
