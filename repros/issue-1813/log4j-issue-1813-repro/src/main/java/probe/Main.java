package probe;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.message.StringMapMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Main {
    public static void main(final String[] args) {
        final Logger slf4j = LoggerFactory.getLogger("PERFORMANCE");
        slf4j.atInfo()
                .setMessage("slf4j fluent")
                .addKeyValue("myDocId", "doc-42")
                .addKeyValue("myReadPageInMs", 17)
                .log();
        slf4j.atInfo()
                .setMessage("slf4j fluent with argument {}")
                .addArgument("arg-1")
                .addKeyValue("myDocId", "doc-43")
                .log();
        LogManager.getLogger("PERFORMANCE")
                .info(new StringMapMessage()
                        .with("message", "log4j map message")
                        .with("myDocId", "doc-44")
                        .with("myReadPageInMs", "17"));
        LogManager.shutdown();
    }
}
