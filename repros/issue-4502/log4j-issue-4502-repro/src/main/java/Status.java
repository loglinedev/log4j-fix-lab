import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.status.StatusData;
import org.apache.logging.log4j.status.StatusListener;
import org.apache.logging.log4j.status.StatusLogger;

final class Status implements StatusListener {

    static final List<String> LINES = new ArrayList<>();

    static void listen() {
        StatusLogger.getLogger().registerListener(new Status());
    }

    static int count(final String text) {
        int n = 0;
        for (final String line : LINES) {
            if (line.contains(text)) {
                n++;
            }
        }
        return n;
    }

    static void print(final String title) {
        System.out.println(title + ": " + LINES.size() + " StatusLogger line(s) at WARN or above");
        for (final String line : LINES) {
            System.out.println("  status> " + line);
        }
        LINES.clear();
    }

    @Override
    public void log(final StatusData data) {
        final Throwable t = data.getThrowable();
        LINES.add(data.getLevel() + " " + data.getMessage().getFormattedMessage() + (t == null ? "" : " <- " + t));
    }

    @Override
    public Level getStatusLevel() {
        return Level.WARN;
    }

    @Override
    public void close() {}
}
