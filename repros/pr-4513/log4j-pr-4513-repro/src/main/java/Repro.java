import java.security.Permission;
import java.util.PropertyPermission;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.status.StatusLogger;

public final class Repro {

    public static void main(final String[] args) {
        final String mode = args[0];
        final String expectedLevel = args[1];
        if ("deny-props".equals(mode)) {
            deny(new PropertyPermission("*", "read,write"));
        } else if ("deny-env".equals(mode)) {
            deny(new RuntimePermission("getenv.*"));
        }
        Level fallbackLevel;
        try {
            fallbackLevel = StatusLogger.getLogger().getFallbackListener().getStatusLevel();
        } catch (final Throwable error) {
            System.out.println("FAIL " + mode + " statuslogger-init expected=no-throw observed=" + describe(error));
            return;
        }
        System.out.println("PASS " + mode + " statuslogger-init expected=no-throw observed=ok");
        System.out.println((expectedLevel.equals(String.valueOf(fallbackLevel)) ? "PASS " : "FAIL ") + mode
                + " level-granted-by-name expected=" + expectedLevel + " observed=" + fallbackLevel);
        if ("policy".equals(mode) || "control".equals(mode)) {
            try {
                LogManager.getLogger(Repro.class).info("api logger works");
                System.out.println("PASS " + mode + " logmanager-getLogger expected=no-throw observed=ok");
            } catch (final Throwable error) {
                System.out.println("FAIL " + mode + " logmanager-getLogger expected=no-throw observed=" + describe(error));
            }
        }
    }

    private static void deny(final Permission denied) {
        System.setSecurityManager(new SecurityManager() {
            @Override
            public void checkPermission(final Permission permission) {
                if (denied.getClass() == permission.getClass()
                        && denied.getName().equals(permission.getName())) {
                    throw new SecurityException("denied by the repro: " + permission);
                }
            }
        });
    }

    private static String describe(final Throwable error) {
        final StringBuilder chain = new StringBuilder(error.toString());
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            chain.append(" <- ").append(cause);
        }
        return chain.toString();
    }
}
