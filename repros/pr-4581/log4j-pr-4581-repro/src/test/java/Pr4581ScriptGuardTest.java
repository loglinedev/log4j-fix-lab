/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to you under the Apache license, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.apache.logging.log4j.core.appender.rolling.action.Action;
import org.apache.logging.log4j.core.appender.rolling.action.DeleteAction;
import org.apache.logging.log4j.core.appender.rolling.action.PathCondition;
import org.apache.logging.log4j.core.appender.rolling.action.ScriptCondition;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.logging.log4j.core.script.Script;
import org.apache.logging.log4j.core.util.Constants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junitpioneer.jupiter.SetSystemProperty;

@SetSystemProperty(key = Constants.SCRIPT_LANGUAGES, value = "groovy")
class Pr4581ScriptGuardTest {

    @TempDir
    Path dir;

    @Test
    void scriptDeleteKeepsTheFileBeingWritten() throws IOException {
        final DefaultConfiguration config = new DefaultConfiguration();
        config.initialize();
        final ScriptCondition script = ScriptCondition.createCondition(new Script("all", "groovy", "pathList"), config);
        assertNotNull(script, "groovy ScriptCondition");
        final DeleteAction delete = DeleteAction.createDeleteAction(
                dir.toString(), false, 1, false, null, PathCondition.EMPTY_ARRAY, script, config);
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
            final Path previous = Paths.get(manager.getFileName());
            Files.write(previous, new byte[] {'a'});
            final RolloverDescription description = strategy.rollover(manager);
            final Path next = Paths.get(manager.getFileName());
            Files.write(next, new byte[] {'b'});
            description.getAsynchronous().execute();
            System.out.println("Pr4581Script: next=" + next.getFileName() + " exists=" + Files.exists(next)
                    + " previous exists=" + Files.exists(previous));
            assertTrue(Files.exists(next), "the file being written is kept by a ScriptCondition Delete");
            assertFalse(Files.exists(previous), "the closed file selected by the script is deleted");
        } finally {
            manager.close();
        }
    }
}
