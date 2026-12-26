package org.apache.logging.repro;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractOutputStreamAppender;
import org.apache.logging.log4j.core.appender.OutputStreamManager;

/**
 * The reporter's steps from #4480: configure {@code <MemoryMappedFile immediateFlush="true">} and read
 * {@code getImmediateFlush()} from the appender after startup. {@code RandomAccessFile} is the control.
 */
public final class Main {

    public static void main(final String[] args) throws Exception {
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        LogManager.getLogger(Main.class).info("hello");
        System.out.printf("log4j-core %s%n", LoggerContext.class.getPackage().getImplementationVersion());
        System.out.printf(
                "%-10s %-10s %-26s %-24s%n",
                "appender", "configured", "appender.getImmediateFlush", "manager.isImmediateFlush");
        for (final String name : new String[] {"MMF_TRUE", "MMF_FALSE", "RAF_TRUE"}) {
            final AbstractOutputStreamAppender<?> appender =
                    (AbstractOutputStreamAppender<?>) ctx.getConfiguration().getAppender(name);
            final OutputStreamManager manager = appender.getManager();
            Object managerFlag;
            try {
                managerFlag = manager.getClass().getMethod("isImmediateFlush").invoke(manager);
            } catch (final NoSuchMethodException e) {
                managerFlag = "n/a";
            }
            System.out.printf(
                    "%-10s %-10s %-26s %-24s%n",
                    name, name.endsWith("TRUE"), appender.getImmediateFlush(), managerFlag);
        }
        LogManager.shutdown();
    }

    private Main() {}
}
