package repro;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.ObjectArrayMessage;
import org.apache.logging.log4j.message.ParameterizedMessage;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

public final class Repro {

    private static final List<String> STATUS = new ArrayList<String>();

    private interface Call {
        void log(Logger logger);
    }

    public static void main(final String[] args) throws Exception {
        final File dir = new File(System.getProperty("repro.dir"));
        StatusLogger.getLogger().registerListener(new StatusListener() {
            @Override
            public void log(final StatusData data) {
                final Throwable thrown = data.getThrowable();
                STATUS.add(data.getLevel() + " " + data.getMessage().getFormattedMessage()
                        + (thrown == null ? "" : " <- " + thrown));
            }

            @Override
            public Level getStatusLevel() {
                return Level.WARN;
            }

            @Override
            public void close() {}
        });
        final Logger logger = LogManager.getLogger("repro.App");
        System.out.println("log4j-core jar : " + jarOf(org.apache.logging.log4j.core.Logger.class));
        System.out.println("message factory: " + logger.getMessageFactory().getClass().getSimpleName());
        System.out.println();

        run(dir, "01 logger.info(\"plain text\")", l -> l.info("plain text"));
        run(dir, "02 new SimpleMessage(\"plain text\")", l -> l.info((Message) new SimpleMessage("plain text")));
        run(dir, "03 logger.info(\"{} {} {}\", 1, 2, \"Bob\")", l -> l.info("{} {} {}", 1, 2, "Bob"));
        run(dir, "04 logger.info(\"{} {} {}\", 1, null, \"Bob\")", l -> l.info("{} {} {}", 1, null, "Bob"));
        run(dir, "05 logger.info(\"{}\", (Object) null)", l -> l.info("{}", (Object) null));
        run(dir, "06 new ParameterizedMessage(\"{} {} {}\", 1, null, \"Bob\")",
                l -> l.info(new ParameterizedMessage("{} {} {}", 1, null, "Bob")));
        run(dir, "07 new ParameterizedMessage(\"text\", (Object[]) null)",
                l -> l.info(new ParameterizedMessage("text", (Object[]) null)));
        run(dir, "08 new ParameterizedMessage(\"text\", new Object[0])",
                l -> l.info(new ParameterizedMessage("text", new Object[0])));
        run(dir, "09 new ObjectArrayMessage(1, 2, \"Bob\")", l -> l.info(new ObjectArrayMessage(1, 2, "Bob")));
        run(dir, "10 new ObjectArrayMessage(1, null, \"Bob\")", l -> l.info(new ObjectArrayMessage(1, null, "Bob")));
        run(dir, "11 new ObjectArrayMessage((Object[]) null)", l -> l.info(new ObjectArrayMessage((Object[]) null)));
        run(dir, "12 new ObjectArrayMessage()", l -> l.info(new ObjectArrayMessage()));
        run(dir, "13 custom Message, getParameters() == null", l -> l.info(new NullParametersMessage()));
        run(dir, "14 logger.info(\"{} {} {}\", 4, 5, \"after\")", l -> l.info("{} {} {}", 4, 5, "after"));
        LogManager.shutdown();
    }

    private static void run(final File dir, final String label, final Call call) throws Exception {
        final File defaults = new File(dir, "default.csv");
        final File nullString = new File(dir, "nullstring.csv");
        final long defaultsBefore = defaults.length();
        final long nullStringBefore = nullString.length();
        STATUS.clear();
        String thrown = "";
        try {
            call.log(LogManager.getLogger("repro.App"));
        } catch (final Throwable t) {
            thrown = t.toString();
        }
        System.out.println(label);
        System.out.println("   default format   : " + added(defaults, defaultsBefore));
        System.out.println("   nullString=NULL  : " + added(nullString, nullStringBefore));
        if (!thrown.isEmpty()) {
            System.out.println("   thrown to caller : " + thrown);
        }
        for (final String status : STATUS) {
            System.out.println("   status logger    : " + status);
        }
    }

    private static String added(final File file, final long from) throws Exception {
        final long length = file.length();
        if (length == from) {
            return "nothing written";
        }
        final byte[] bytes = new byte[(int) (length - from)];
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            raf.seek(from);
            raf.readFully(bytes);
        }
        return "[" + new String(bytes, StandardCharsets.UTF_8).replace("\r", "\\r").replace("\n", "\\n") + "]";
    }

    private static String jarOf(final Class<?> type) {
        final String path = type.getProtectionDomain().getCodeSource().getLocation().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static final class NullParametersMessage implements Message {
        private static final long serialVersionUID = 1L;

        @Override
        public String getFormattedMessage() {
            return "custom";
        }

        @Override
        public String getFormat() {
            return "custom";
        }

        @Override
        public Object[] getParameters() {
            return null;
        }

        @Override
        public Throwable getThrowable() {
            return null;
        }
    }
}
