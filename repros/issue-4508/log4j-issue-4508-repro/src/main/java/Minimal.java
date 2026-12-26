import org.apache.logging.log4j.util.SortedArrayStringMap;

public class Minimal {
  public static void main(String[] args) {
    SortedArrayStringMap eventMap = new SortedArrayStringMap();
    eventMap.putValue("span_id", "s");
    eventMap.putValue("trace_flags", "f");
    eventMap.putValue("trace_id", "t");
    eventMap.clear();

    SortedArrayStringMap threadContext = new SortedArrayStringMap(16);
    threadContext.putValue("a", "1");
    threadContext.putValue("b", "2");
    threadContext.putValue("c", "3");
    threadContext.putValue("d", "4");

    eventMap.putAll(threadContext);
    try {
      eventMap.putValue("span_id", "s");
      System.out.println("PASS size=" + eventMap.size() + " " + eventMap);
    } catch (RuntimeException e) {
      System.out.println("FAIL " + e);
    }
  }
}
