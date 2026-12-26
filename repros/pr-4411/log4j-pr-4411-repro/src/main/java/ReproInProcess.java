import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AppenderLoggingException;
import org.apache.logging.log4j.core.appender.nosql.AbstractNoSqlConnection;
import org.apache.logging.log4j.core.appender.nosql.DefaultNoSqlObject;
import org.apache.logging.log4j.core.appender.nosql.NoSqlAppender;
import org.apache.logging.log4j.core.appender.nosql.NoSqlObject;
import org.apache.logging.log4j.core.appender.nosql.NoSqlProvider;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.layout.MessageLayout;
import org.apache.logging.log4j.message.StringMapMessage;

public final class ReproInProcess {

    static final List<Map<String, Object>> STORED = new ArrayList<>();

    static final class FakeConnection extends AbstractNoSqlConnection<Map<String, Object>, DefaultNoSqlObject> {
        private final Set<Object> primaryKeys = new HashSet<>();

        public boolean isReservedFieldName(final String fieldName) {
            return "_id".equals(fieldName);
        }

        @Override
        public DefaultNoSqlObject createObject() {
            return new DefaultNoSqlObject();
        }

        @Override
        public DefaultNoSqlObject[] createList(final int length) {
            return new DefaultNoSqlObject[length];
        }

        @Override
        public void insertObject(final NoSqlObject<Map<String, Object>> object) {
            final Map<String, Object> document = object.unwrap();
            if (document.containsKey("_id") && !primaryKeys.add(document.get("_id"))) {
                throw new AppenderLoggingException("E11000 duplicate key: _id=" + document.get("_id"));
            }
            STORED.add(document);
        }

        @Override
        protected void closeImpl() {}
    }

    static final class FakeProvider implements NoSqlProvider<FakeConnection> {
        private final FakeConnection connection = new FakeConnection();

        @Override
        public FakeConnection getConnection() {
            return connection;
        }

        @Override
        public String toString() {
            return "FakeProvider";
        }
    }

    public static void main(final String[] args) {
        final LoggerContext context = (LoggerContext) LogManager.getContext(false);
        final Configuration configuration = context.getConfiguration();
        final NoSqlAppender appender = NoSqlAppender.newBuilder()
                .setName("fake")
                .setProvider(new FakeProvider())
                .setLayout(MessageLayout.createLayout())
                .setConfiguration(configuration)
                .build();
        appender.start();
        configuration.addAppender(appender);
        configuration.getRootLogger().addAppender(appender, Level.INFO, null);
        context.updateLoggers();

        final Logger logger = LogManager.getLogger(ReproInProcess.class);
        logger.info(new StringMapMessage().with("_id", "fixed-id").with("user", "u1").with("_rev", "r1"));
        logger.info(new StringMapMessage().with("_id", "fixed-id").with("user", "u2").with("_rev", "r2"));
        LogManager.shutdown();

        final List<Object> users = new ArrayList<>();
        final List<Object> revs = new ArrayList<>();
        boolean idCopied = false;
        for (final Map<String, Object> document : STORED) {
            users.add(document.get("user"));
            revs.add(document.get("_rev"));
            idCopied |= document.containsKey("_id");
        }
        System.out.println((STORED.size() == 2 ? "PASS " : "FAIL ") + "both-events-stored expected=2 observed="
                + STORED.size() + " users=" + users);
        System.out.println((!idCopied && !STORED.isEmpty() ? "PASS " : "FAIL ")
                + "reserved-_id-not-copied expected=no _id key observed=" + STORED);
        System.out.println((revs.contains("r1") ? "PASS " : "FAIL ")
                + "non-reserved-_rev-kept-control expected=r1 present observed=" + revs);
    }
}
