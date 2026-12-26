import org.apache.logging.log4j.core.util.Clock;

/** A clock that returns the time the test sets, never the wall clock. */
public class ScriptedClock implements Clock {

    static volatile long now = 12_345L;

    @Override
    public long currentTimeMillis() {
        return now;
    }
}
