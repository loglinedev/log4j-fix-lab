import static org.junit.Assert.assertNotNull;

import java.security.Permission;
import org.apache.logging.log4j.test.junit.SecurityManagerTestRule;
import org.junit.Rule;
import org.junit.Test;

public class DownstreamRuleTest {

    @Rule
    public final SecurityManagerTestRule rule = new SecurityManagerTestRule(new SecurityManager() {
        @Override
        public void checkPermission(final Permission perm) {}
    });

    @Test
    public void managerIsInstalled() {
        assertNotNull(System.getSecurityManager());
    }
}
