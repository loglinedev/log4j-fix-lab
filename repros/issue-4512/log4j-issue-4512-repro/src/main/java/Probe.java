import org.apache.log4j.Logger;
import org.apache.log4j.Level;
import org.apache.log4j.spi.LoggingEvent;
public class Probe {
    public static void main(String[] a) throws Throwable {
        Logger log = Logger.getLogger("probe");
        System.out.println("getLogger ok: " + log.getClass().getName() + " repo " + log.getLoggerRepository());
        String[] steps = {"error", "setLevel", "newEvent", "addAppender", "callAppenders", "getAllAppenders", "removeAllAppenders"};
        for (String s : steps) {
            try {
                switch (s) {
                    case "error": log.error("hello"); break;
                    case "setLevel": log.setLevel(Level.INFO); break;
                    case "newEvent": new LoggingEvent("x", log, Level.INFO, "m", null); break;
                    case "addAppender": log.addAppender(new org.apache.log4j.varia.NullAppender()); break;
                    case "callAppenders": log.callAppenders(new LoggingEvent("x", log, Level.INFO, "m", null)); break;
                    case "getAllAppenders": System.out.println("  has appenders: " + log.getAllAppenders().hasMoreElements()); break;
                    default: log.removeAllAppenders();
                }
                System.out.println(s + ": ok");
            } catch (Throwable t) {
                StackTraceElement[] st = t.getStackTrace();
                System.out.println(s + ": " + t + " at " + (st.length > 0 ? st[0] : "?") + (st.length > 1 ? " <- " + st[1] : ""));
            }
        }
    }
}
