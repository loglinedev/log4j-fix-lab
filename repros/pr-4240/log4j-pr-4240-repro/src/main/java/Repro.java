import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.message.MessageFactory;
import org.apache.logging.log4j.message.StringFormatterMessageFactory;
import org.apache.logging.log4j.spi.ExtendedLogger;
import org.apache.logging.log4j.spi.LoggerContext;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

public final class Repro {

    private static final String NAME = "com.foo";
    private static final String TEXT = "braces {} percent %s";
    private static final List<String> STATUS = new ArrayList<>();

    public static void main(final String[] args) {
        StatusLogger.getLogger().registerListener(new StatusListener() {
            @Override
            public void log(final StatusData data) {
                STATUS.add(data.getLevel() + " " + data.getMessage().getFormattedMessage());
            }

            @Override
            public Level getStatusLevel() {
                return Level.WARN;
            }

            @Override
            public void close() {}
        });
        StatusLogger.getLogger().warn("listener self-check");
        final LoggerContext context = LogManager.getContext(false);
        System.out.println("context: " + context.getClass().getName());
        final MessageFactory printf = StringFormatterMessageFactory.INSTANCE;

        final Logger first = LogManager.getLogger(NAME);
        final Logger second = LogManager.getLogger(NAME, printf);
        final Logger third = LogManager.getLogger(NAME, (MessageFactory) null);
        final Logger again = LogManager.getLogger(NAME, printf);

        System.out.println("1 getLogger(name)            factory=" + factory(first));
        System.out.println("2 getLogger(name, printf)    factory=" + factory(second) + " sameInstanceAs1=" + (second == first));
        System.out.println("3 getLogger(name, null)      factory=" + factory(third) + " sameInstanceAs1=" + (third == first));
        System.out.println("4 getLogger(name, printf)    factory=" + factory(again) + " sameInstanceAs2=" + (again == second));
        System.out.println("hasLogger(name)=" + context.hasLogger(NAME) + " hasLogger(name, printf)="
                + context.hasLogger(NAME, printf) + " hasLogger(\"never\", printf)=" + context.hasLogger("never", printf));

        first.info(TEXT, "FROM-1");
        second.info(TEXT, "FROM-2");
        third.info(TEXT, "FROM-3");

        final Logger reversedFirst = LogManager.getLogger("com.bar", printf);
        final Logger reversedSecond = LogManager.getLogger("com.bar");
        System.out.println("5 getLogger(bar, printf)     factory=" + factory(reversedFirst));
        System.out.println("6 getLogger(bar)             factory=" + factory(reversedSecond) + " sameInstanceAs5="
                + (reversedSecond == reversedFirst));
        reversedFirst.info(TEXT, "FROM-5");
        reversedSecond.info(TEXT, "FROM-6");

        int mismatch = 0;
        for (final String line : STATUS) {
            if (line.contains("message factory")) {
                mismatch++;
            }
        }
        System.out.println("status listener: " + STATUS.size() + " entries at WARN or above, " + mismatch
                + " about the message factory");
        for (final String line : STATUS) {
            System.out.println("  status: " + (line.length() > 400 ? line.substring(0, 400) : line));
        }
    }

    private static String factory(final Logger logger) {
        final Object factory = ((ExtendedLogger) logger).getMessageFactory();
        return factory == null ? "null" : factory.getClass().getSimpleName();
    }
}
