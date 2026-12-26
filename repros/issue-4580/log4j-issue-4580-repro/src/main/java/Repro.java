import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.apache.logging.log4j.core.appender.rolling.DirectWriteRolloverStrategy;
import org.apache.logging.log4j.core.appender.rolling.NoOpTriggeringPolicy;
import org.apache.logging.log4j.core.appender.rolling.RolloverDescription;
import org.apache.logging.log4j.core.appender.rolling.RollingFileManager;
import org.apache.logging.log4j.core.appender.rolling.action.Action;
import org.apache.logging.log4j.core.appender.rolling.action.DeleteAction;
import org.apache.logging.log4j.core.appender.rolling.action.IfFileName;
import org.apache.logging.log4j.core.appender.rolling.action.PathCondition;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.layout.PatternLayout;

public class Repro {
    public static void main(final String[] args) throws Exception {
        final Path dir = Files.createTempDirectory("issue4580");
        final Configuration config = new DefaultConfiguration();
        final DeleteAction delete = DeleteAction.createDeleteAction(
                dir.toString(), false, 1, false, null,
                new PathCondition[] {IfFileName.createNameCondition("test-2.log", null)}, null, config);
        final DirectWriteRolloverStrategy strategy = DirectWriteRolloverStrategy.newBuilder()
                .setCustomActions(new Action[] {delete})
                .setConfig(config)
                .build();
        final RollingFileManager manager = RollingFileManager.getFileManager(
                null, dir.resolve("test-%i.log").toString(), true, true, NoOpTriggeringPolicy.createPolicy(),
                strategy, null, PatternLayout.createDefaultLayout(config), 8192, true, false, null, null, null,
                config);
        try {
            manager.initialize();
            Files.write(Paths.get(manager.getFileName()), "first".getBytes());
            final RolloverDescription description = strategy.rollover(manager);
            final Path next = Paths.get(manager.getFileName());
            System.out.println("next file = " + next.getFileName());
            Files.write(next, "event written before the async action ran".getBytes());
            description.getAsynchronous().execute();
            final boolean kept = Files.exists(next);
            System.out.println("next file exists after async Delete = " + kept);
            System.out.println(kept ? "PASS file being written is kept" : "FAIL async Delete removed the file being written: " + next.getFileName());
        } finally {
            manager.close();
        }
    }
}
