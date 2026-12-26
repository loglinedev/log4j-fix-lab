    @Test
    @Issue("https://github.com/apache/logging-log4j2/issues/4574")
    void testFailedWriteDoesNotIncreaseFileSize(@TempDir final Path tempDir) throws IOException {
        final File file = tempDir.resolve("failed-write.log").toFile();
        final java.util.concurrent.atomic.AtomicBoolean failWrites = new java.util.concurrent.atomic.AtomicBoolean();
        final OutputStream os = new java.io.FilterOutputStream(new FileOutputStream(file, true)) {
            @Override
            public void write(final byte[] b, final int off, final int len) throws IOException {
                if (failWrites.get()) {
                    throw new IOException("Simulated write failure");
                }
                out.write(b, off, len);
            }
        };
        final byte[] lost = "lost".getBytes(StandardCharsets.US_ASCII);
        final byte[] kept = "kept".getBytes(StandardCharsets.US_ASCII);
        try (final RollingFileManager manager = new RollingFileManager(
                null,
                file.getAbsolutePath(),
                file.getAbsolutePath() + ".%i",
                os,
                true,
                false,
                0,
                System.currentTimeMillis(),
                NoOpTriggeringPolicy.INSTANCE,
                null,
                null,
                PatternLayout.createDefaultLayout(),
                null,
                null,
                null,
                false,
                ByteBuffer.allocate(256))) {
            failWrites.set(true);
            org.junit.jupiter.api.Assertions.assertThrows(
                    org.apache.logging.log4j.core.appender.AppenderLoggingException.class,
                    () -> manager.writeToDestination(lost, 0, lost.length));
            failWrites.set(false);
            manager.writeToDestination(kept, 0, kept.length);
            assertEquals(kept.length, file.length());
            assertEquals(file.length(), manager.getFileSize());
        }
    }

