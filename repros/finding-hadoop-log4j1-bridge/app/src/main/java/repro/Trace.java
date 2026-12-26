package repro;

import java.util.Properties;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;

public final class Trace {

    private static String describe(String label) {
        LoggerContext context = (LoggerContext) LogManager.getContext(Trace.class.getClassLoader(), false);
        return label + ": context@" + Integer.toHexString(System.identityHashCode(context)) + " state=" + context.getState()
                + " config=" + context.getConfiguration().getClass().getSimpleName();
    }

    public static void main(String[] args) {
        org.apache.log4j.Logger early = org.apache.log4j.Logger.getLogger("repro.trace");
        org.apache.logging.log4j.core.Logger earlyCore =
                (org.apache.logging.log4j.core.Logger) LogManager.getLogger("repro.trace");
        LoggerContext earlyContext = earlyCore.getContext();
        System.out.println("TRACE " + describe("before reset"));
        org.apache.log4j.LogManager.resetConfiguration();
        System.out.println("TRACE early logger's context@" + Integer.toHexString(System.identityHashCode(earlyContext))
                + " state after reset=" + earlyContext.getState());
        Properties props = new Properties();
        props.setProperty("log4j.rootLogger", "DEBUG,C");
        props.setProperty("log4j.appender.C", "org.apache.log4j.ConsoleAppender");
        props.setProperty("log4j.appender.C.layout", "org.apache.log4j.PatternLayout");
        org.apache.log4j.PropertyConfigurator.configure(props);
        System.out.println("TRACE " + describe("after configure"));
        org.apache.logging.log4j.core.Logger lateCore =
                (org.apache.logging.log4j.core.Logger) LogManager.getLogger("repro.trace");
        System.out.println("TRACE same core logger object=" + (earlyCore == lateCore) + " early level=" + earlyCore.getLevel()
                + " late level=" + lateCore.getLevel() + " early log4j1 debug=" + early.isDebugEnabled());
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }
}
