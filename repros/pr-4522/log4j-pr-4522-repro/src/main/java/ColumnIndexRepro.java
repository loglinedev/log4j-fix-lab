import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.message.StringMapMessage;

/**
 * One scenario per JVM. Creates one table in an in-memory database, logs through the JDBC appender
 * of the configuration file given on the command line of the JVM, then reads the row back.
 * Arguments: scenario name, JDBC URL.
 */
public final class ColumnIndexRepro {

    private static final Map<String, String[]> SCENARIOS = new LinkedHashMap<>();

    static {
        put("A-source-first-varchar", "id VARCHAR(255), level VARCHAR(255), msg VARCHAR(255)", "map");
        put("B-source-first-int", "id INTEGER, level VARCHAR(255), msg VARCHAR(255)", "map");
        put("C-source-middle", "level VARCHAR(255), id VARCHAR(255), msg VARCHAR(255)", "map");
        put("D-literal-default-type", "seq INTEGER, level VARCHAR(255), ts TIMESTAMP, msg VARCHAR(255)", "plain");
        put("E-literal-date-type-first", "created TIMESTAMP, level VARCHAR(255), msg VARCHAR(255)", "plain");
        put("F-literal-date-type-last", "level VARCHAR(255), msg VARCHAR(255), created TIMESTAMP", "plain");
        put("G-literal-contextmap-type", "tag VARCHAR(255), level VARCHAR(255), msg VARCHAR(255)", "plain");
        put("H-mapping-plus-column", "id VARCHAR(255), level VARCHAR(255), ts TIMESTAMP", "map");
        put(
                "I-manual-example",
                "seq INTEGER, level VARCHAR(255), msg VARCHAR(255), ts TIMESTAMP, mdc OTHER, resource VARCHAR(255)",
                "map");
        put("J-all-source", "id VARCHAR(255), msg VARCHAR(255)", "map");
        put("K-source-first-plain", "id VARCHAR(255), level VARCHAR(255), msg VARCHAR(255)", "plain");
        put("L-buffered", "id VARCHAR(255), level VARCHAR(255), msg VARCHAR(255)", "map2");
        put("M-buffered-all-source", "id VARCHAR(255), msg VARCHAR(255)", "map2");
        put(
                "N-manual-example-columnType",
                "seq INTEGER, level VARCHAR(255), msg VARCHAR(255), ts TIMESTAMP, mdc OTHER, resource VARCHAR(255)",
                "map");
    }

    private static void put(final String name, final String columns, final String kind) {
        SCENARIOS.put(name, new String[] {columns, kind});
    }

    public static void main(final String[] args) throws Exception {
        final String scenario = args[0];
        final String url = args[1];
        final String[] spec = SCENARIOS.get(scenario);
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE logs (" + spec[0] + ")");
            System.out.println("-- " + scenario + " | " + connection.getMetaData().getDatabaseProductName() + " "
                    + connection.getMetaData().getDatabaseProductVersion().split(" ")[0] + " | logs (" + spec[0]
                    + ") | message: " + spec[1]);
            final Logger logger = LogManager.getLogger("repro");
            ThreadContext.put("user", "alice");
            final int events = "map2".equals(spec[1]) ? 2 : 1;
            for (int i = 0; i < events; i++) {
                try {
                    if ("plain".equals(spec[1])) {
                        logger.error("plain text");
                    } else {
                        final StringMapMessage message = new StringMapMessage();
                        message.put("id", "7");
                        message.put("text", "hello");
                        message.put("resourceId", "res-1");
                        logger.error(message);
                    }
                    System.out.println("   log call " + (i + 1) + ": returned");
                } catch (final Throwable t) {
                    Throwable root = t;
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    final String text = String.valueOf(root.getMessage()).split("\n")[0];
                    System.out.println("   log call " + (i + 1) + ": THROWS " + root.getClass().getSimpleName() + ": "
                            + text.substring(0, Math.min(170, text.length())));
                }
            }
            LogManager.shutdown();
            int rows = 0;
            try (ResultSet resultSet = statement.executeQuery("SELECT * FROM logs")) {
                final ResultSetMetaData metaData = resultSet.getMetaData();
                while (resultSet.next()) {
                    rows++;
                    final StringBuilder sb = new StringBuilder("   row " + rows + ":");
                    for (int c = 1; c <= metaData.getColumnCount(); c++) {
                        sb.append(' ').append(metaData.getColumnLabel(c).toLowerCase()).append('=');
                        final String type = metaData.getColumnTypeName(c);
                        if (type.startsWith("TIMESTAMP")) {
                            sb.append(resultSet.getTimestamp(c) == null ? "NULL" : "<timestamp>");
                        } else if (type.contains("OTHER") || type.contains("JAVA_OBJECT")) {
                            sb.append(resultSet.getBytes(c) == null ? "NULL" : "<object>");
                        } else {
                            final String value = resultSet.getString(c);
                            sb.append(value == null ? "NULL" : "[" + value + "]");
                        }
                    }
                    System.out.println(sb);
                }
            }
            System.out.println("   rows: " + rows);
        }
    }
}
