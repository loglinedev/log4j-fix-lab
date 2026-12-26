package probe;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.Core;
import org.apache.logging.log4j.core.Layout;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginElement;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;

@Plugin(name = "ChainedFile", category = Core.CATEGORY_NAME, elementType = Appender.ELEMENT_TYPE, printObject = true)
public final class ChainedFileAppender extends AbstractAppender {

    static final byte[] SEPARATOR = " #".getBytes(StandardCharsets.US_ASCII);
    private static final HexFormat HEX = HexFormat.of();

    private final Path file;
    private final Mac mac;
    private byte[] previous = new byte[32];
    private OutputStream out;

    private ChainedFileAppender(
            final String name, final Layout<? extends Serializable> layout, final Path file, final byte[] key)
            throws Exception {
        super(name, null, layout, true, Property.EMPTY_ARRAY);
        this.file = file;
        this.mac = newMac(key);
    }

    static Mac newMac(final byte[] key) throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac;
    }

    @PluginFactory
    public static ChainedFileAppender createAppender(
            @PluginAttribute("name") final String name,
            @PluginAttribute("fileName") final String fileName,
            @PluginAttribute("key") final String key,
            @PluginElement("Layout") final Layout<? extends Serializable> layout)
            throws Exception {
        return new ChainedFileAppender(name, layout, Path.of(fileName), key.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void start() {
        try {
            out = new BufferedOutputStream(Files.newOutputStream(file), 64 * 1024);
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
        super.start();
    }

    @Override
    public void append(final LogEvent event) {
        final byte[] line = getLayout().toByteArray(event);
        int length = line.length;
        while (length > 0 && (line[length - 1] == '\n' || line[length - 1] == '\r')) {
            length--;
        }
        synchronized (this) {
            mac.update(previous);
            mac.update(line, 0, length);
            previous = mac.doFinal();
            try {
                out.write(line, 0, length);
                out.write(SEPARATOR);
                out.write(HEX.formatHex(previous).getBytes(StandardCharsets.US_ASCII));
                out.write('\n');
            } catch (final IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @Override
    public boolean stop(final long timeout, final TimeUnit timeUnit) {
        final boolean stopped = super.stop(timeout, timeUnit);
        synchronized (this) {
            try {
                out.close();
            } catch (final IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return stopped;
    }
}
