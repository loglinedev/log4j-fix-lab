import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.RollingFileAppender;

public final class ReporterSteps {

    public static void main(final String[] args) throws Exception {
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        Logger logger = LogManager.getLogger("zst");
        RollingFileAppender appender = ctx.getConfiguration().getAppender("zst");
        for (int i = 1; i <= 50; i++) logger.info("line-" + i);
        appender.getManager().rollover();
        for (int i = 51; i <= 100; i++) logger.info("line-" + i);
        ctx.stop(30, TimeUnit.SECONDS);

        final File logs = new File("logs");
        final StringBuilder files = new StringBuilder();
        final File[] list = logs.listFiles();
        Arrays.sort(list);
        for (final File f : list) {
            files.append(' ').append(f.getName()).append('=').append(f.length()).append('B');
        }
        final StringBuilder expected = new StringBuilder();
        for (int i = 1; i <= 50; i++) {
            expected.append("line-").append(i).append(System.lineSeparator());
        }
        final byte[] expectedBytes = expected.toString().getBytes(StandardCharsets.UTF_8);
        Files.write(new File("expected-app-1.txt").toPath(), expectedBytes);
        final File archive = new File(logs, "app-1.log.zst");
        final File leftover = new File(logs, "app-1.log");
        String verdict;
        if (!archive.exists()) {
            verdict = "FAIL: logs/app-1.log.zst missing";
        } else if (archive.length() == 0) {
            verdict = "FAIL: logs/app-1.log.zst is 0 bytes";
        } else {
            try (InputStream in = new com.github.luben.zstd.ZstdInputStream(Files.newInputStream(archive.toPath()));
                    ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                final byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                }
                verdict = Arrays.equals(expectedBytes, out.toByteArray())
                        ? "PASS: logs/app-1.log.zst decompresses to lines 1-50, byte for byte"
                        : "FAIL: logs/app-1.log.zst decompresses to " + out.size() + " bytes, expected "
                                + expectedBytes.length;
            } catch (final Throwable e) {
                verdict = "FAIL: logs/app-1.log.zst unreadable: " + e;
            }
        }
        if (leftover.exists()) {
            verdict += "; FAIL: logs/app-1.log remains uncompressed (" + leftover.length() + "B)";
        } else {
            verdict += "; no logs/app-1.log";
        }
        System.out.println("REPORTER files:" + files);
        System.out.println("REPORTER " + verdict);
    }
}
