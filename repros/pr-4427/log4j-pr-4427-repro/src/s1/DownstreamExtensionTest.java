import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.security.Permission;
import org.apache.logging.log4j.test.junit.SecurityManagerExtension;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class DownstreamExtensionTest {

    private static final SecurityManager MANAGER = new SecurityManager() {
        @Override
        public void checkPermission(final Permission perm) {}
    };

    @RegisterExtension
    final SecurityManagerExtension extension = new SecurityManagerExtension(MANAGER);

    @Test
    void managerIsInstalledDuringTheTest() {
        assertSame(MANAGER, System.getSecurityManager());
    }

    @AfterAll
    static void managerIsRestoredAfterTheTest() {
        assertNull(System.getSecurityManager());
        System.out.println("after all tests: security manager = " + System.getSecurityManager());
    }
}
