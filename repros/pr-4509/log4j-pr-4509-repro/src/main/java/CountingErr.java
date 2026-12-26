import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class CountingErr extends OutputStream {
    private static final byte[] WORD = "ArrayIndexOutOfBoundsException".getBytes(StandardCharsets.US_ASCII);
    private static final int KEEP = 4000;
    private final byte[] head = new byte[KEEP];
    private int kept;
    private long total;
    private int matched;
    private long mentions;

    @Override
    public synchronized void write(final int b) {
        if (kept < KEEP) {
            head[kept++] = (byte) b;
        }
        total++;
        if (b == WORD[matched]) {
            matched++;
            if (matched == WORD.length) {
                mentions++;
                matched = 0;
            }
        } else {
            matched = b == WORD[0] ? 1 : 0;
        }
    }

    public synchronized long total() {
        return total;
    }

    public synchronized long mentions() {
        return mentions;
    }

    public synchronized String head() {
        return new String(head, 0, kept, StandardCharsets.UTF_8);
    }
}
