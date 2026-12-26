package org.apache.logging.repro;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.MemoryMappedFileAppender;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;

/**
 * The minimal case: no configuration file. Builds the appender through its builder for each setting, appends 100
 * events that are not end-of-batch, and prints how often the manager's {@code flush()}, which is
 * {@code MappedByteBuffer.force()}, ran.
 */
public final class Minimal {

    public static void main(final String[] args) {
        final int events = 100;
        System.out.printf(
                "%-28s %-26s %-22s%n", "builder call", "appender.getImmediateFlush", "force() calls / " + events);
        for (final String setting : new String[] {"setImmediateFlush(true)", "setImmediateFlush(false)", "not set"}) {
            final String file = "target/minimal-" + setting.replaceAll("[^a-z]", "") + ".log";
            final CountingManager manager = CountingManager.register(file, 1 << 16);
            MemoryMappedFileAppender.Builder<?> builder =
                    MemoryMappedFileAppender.newBuilder().setName(setting).setFileName(file);
            if (setting.contains("true")) {
                builder = builder.setImmediateFlush(true);
            } else if (setting.contains("false")) {
                builder = builder.setImmediateFlush(false);
            }
            final MemoryMappedFileAppender appender = builder.build();
            appender.start();
            final LogEvent event = Log4jLogEvent.newBuilder()
                    .setLoggerName("minimal")
                    .setLevel(Level.INFO)
                    .setMessage(new SimpleMessage("event"))
                    .build();
            for (int i = 0; i < events; i++) {
                appender.append(event);
            }
            System.out.printf(
                    "%-28s %-26s %-22s%n", setting, appender.getImmediateFlush(), manager.flushCalls.get());
            appender.stop();
            manager.close();
        }
    }

    private Minimal() {}
}
