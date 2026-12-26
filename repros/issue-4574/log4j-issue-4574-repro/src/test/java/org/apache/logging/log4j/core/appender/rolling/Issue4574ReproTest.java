/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements. See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to you under the Apache license, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the license for the specific language governing permissions and
 * limitations under the license.
 */
package org.apache.logging.log4j.core.appender.rolling;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.logging.log4j.core.appender.rolling.action.AbstractAction;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.NullConfiguration;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class Issue4574ReproTest {

    @Test
    void resumesWritingAfterTransientReopenFailure(@TempDir final Path tempDir) throws Exception {
        final File active = tempDir.resolve("app.log").toFile();
        final File archive = tempDir.resolve("app-1.log").toFile();
        final RolloverStrategy blockReopen = manager -> new RolloverDescriptionImpl(
                active.getPath(), false, new AbstractAction() {
                    @Override
                    public boolean execute() throws java.io.IOException {
                        Files.move(active.toPath(), archive.toPath());
                        Files.createDirectory(active.toPath());
                        return true;
                    }
                }, null);
        final Configuration configuration = new NullConfiguration();
        final RollingFileManager manager = RollingFileManager.getFileManager(
                active.getPath(),
                tempDir.resolve("app-%i.log").toString(),
                true,
                false,
                NoOpTriggeringPolicy.INSTANCE,
                blockReopen,
                null,
                PatternLayout.createDefaultLayout(),
                0,
                true,
                false,
                null,
                null,
                null,
                configuration);
        assertNotNull(manager);
        manager.initialize();
        final byte[] before = "before\n".getBytes(StandardCharsets.UTF_8);
        manager.writeBytes(before, 0, before.length);
        manager.flush();

        manager.rollover();
        assertTrue(active.isDirectory());
        Files.delete(active.toPath());

        final byte[] marker = "marker\n".getBytes(StandardCharsets.UTF_8);
        Throwable failure = null;
        try {
            manager.writeBytes(marker, 0, marker.length);
            manager.flush();
        } catch (final Throwable t) {
            failure = t;
        }
        manager.close();
        System.out.println("4574 write after restore: " + (failure == null ? "ok" : failure + " / cause " + failure.getCause()));
        System.out.println("4574 active exists=" + active.exists() + " content=" + (active.isFile() ? new String(Files.readAllBytes(active.toPath()), StandardCharsets.UTF_8).trim() : "-"));
        assertEquals(null, failure);
        assertEquals("marker", new String(Files.readAllBytes(active.toPath()), StandardCharsets.UTF_8).trim());
    }
}
