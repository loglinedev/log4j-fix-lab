package example;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ForeignApiUser {

    private static final Logger LOGGER = LoggerFactory.getLogger(ForeignApiUser.class);

    private ForeignApiUser() {}

    public static void greet(final String name) {
        LOGGER.info("hello {}", name);
    }
}
