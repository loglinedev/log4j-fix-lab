/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to you under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.logging.log4j.core.appender.rolling;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.apache.logging.log4j.core.appender.rolling.action.Action;
import org.apache.logging.log4j.core.appender.rolling.action.DeleteAction;
import org.apache.logging.log4j.core.appender.rolling.action.IfFileName;
import org.apache.logging.log4j.core.appender.rolling.action.PathCondition;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class Issue4580ReproTest {

    @TempDir
    Path dir;

    @Test
    void asyncDeleteRunningAfterNextFileIsOpenedKeepsIt() throws Exception {
        final Configuration config = new DefaultConfiguration();
        final DeleteAction delete = DeleteAction.createDeleteAction(
                dir.toString(),
                false,
                1,
                false,
                null,
                new PathCondition[] {IfFileName.createNameCondition("test-2.log", null)},
                null,
                config);
        final DirectWriteRolloverStrategy strategy = DirectWriteRolloverStrategy.newBuilder()
                .setCustomActions(new Action[] {delete})
                .setConfig(config)
                .build();
        final RollingFileManager manager = RollingFileManager.getFileManager(
                null,
                dir.resolve("test-%i.log").toString(),
                true,
                true,
                NoOpTriggeringPolicy.createPolicy(),
                strategy,
                null,
                PatternLayout.createDefaultLayout(config),
                8192,
                true,
                false,
                null,
                null,
                null,
                config);
        try {
            manager.initialize();
            Files.write(Paths.get(manager.getFileName()), "first".getBytes());
            final RolloverDescription description = strategy.rollover(manager);
            final Path next = Paths.get(manager.getFileName());
            System.out.println("Issue4580: next file = " + next.getFileName());
            Files.write(next, "event written before the async action ran".getBytes());
            description.getAsynchronous().execute();
            System.out.println("Issue4580: next file exists after async Delete = " + Files.exists(next));
            assertTrue(Files.exists(next), "async Delete removed the file being written: " + next.getFileName());
        } finally {
            manager.close();
        }
    }
}
