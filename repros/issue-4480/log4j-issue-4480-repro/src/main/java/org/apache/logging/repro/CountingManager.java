package org.apache.logging.repro;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.core.appender.AbstractManager;
import org.apache.logging.log4j.core.appender.MemoryMappedFileManager;
import org.apache.logging.log4j.core.util.NullOutputStream;

/**
 * A {@link MemoryMappedFileManager} whose {@code flush()} and {@code drain()} count their calls and then run the
 * real method. {@code flush()} is the only caller of {@code MappedByteBuffer.force()} in the manager, and
 * {@code drain()} is the remap on the encoder path.
 *
 * It is registered in the manager registry under the file name before the configuration starts, so the stock
 * {@code MemoryMappedFileAppender.Builder.build()} finds it there and the appender under test is the real one.
 */
public final class CountingManager extends MemoryMappedFileManager {

    final AtomicLong flushCalls = new AtomicLong();
    final AtomicLong flushNanos = new AtomicLong();
    final AtomicLong drainCalls = new AtomicLong();

    private CountingManager(final RandomAccessFile raf, final String name, final int regionLength)
            throws IOException {
        super(raf, name, NullOutputStream.getInstance(), false, 0, regionLength, null, null, false);
    }

    static CountingManager register(final String fileName, final int regionLength) {
        return AbstractManager.getManager(
                fileName,
                (name, ignored) -> {
                    try {
                        final File file = new File(name);
                        file.getParentFile().mkdirs();
                        file.delete();
                        final RandomAccessFile raf = new RandomAccessFile(name, "rw");
                        raf.setLength(regionLength);
                        return new CountingManager(raf, name, regionLength);
                    } catch (final IOException e) {
                        throw new IllegalStateException(e);
                    }
                },
                null);
    }

    @Override
    public synchronized void flush() {
        final long start = System.nanoTime();
        super.flush();
        flushNanos.addAndGet(System.nanoTime() - start);
        flushCalls.incrementAndGet();
    }

    @Override
    public ByteBuffer drain(final ByteBuffer buf) {
        drainCalls.incrementAndGet();
        return super.drain(buf);
    }
}
