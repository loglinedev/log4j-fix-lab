import org.apache.logging.log4j.LogManager;

public class Main {
    public static void main(String[] args) {
        long ts = System.currentTimeMillis();
        LogManager.getLogger("test");
        System.out.println(System.currentTimeMillis() - ts);
    }
}
