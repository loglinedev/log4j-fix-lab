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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.logging.log4j.core.appender.rolling.action.DeleteAction;
import org.apache.logging.log4j.core.appender.rolling.action.DeletingVisitor;
import org.apache.logging.log4j.core.appender.rolling.action.IfFileName;
import org.apache.logging.log4j.core.appender.rolling.action.PathCondition;
import org.apache.logging.log4j.core.appender.rolling.action.ScriptCondition;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.script.Script;
import org.apache.logging.log4j.core.util.Constants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junitpioneer.jupiter.SetSystemProperty;

@SetSystemProperty(key = Constants.SCRIPT_LANGUAGES, value = "groovy")
class Pr4581NoApiProbeTest {

    @TempDir
    Path dir;

    private static DeletingVisitor skipping(final DeleteAction delete, final Path keep) {
        return new DeletingVisitor(delete.getBasePath(), delete.getPathConditions(), delete.isTestMode()) {
            @Override
            protected void delete(final Path file) throws IOException {
                if (!file.equals(keep)) {
                    super.delete(file);
                }
            }
        };
    }

    @Test
    void conditionDeleteThroughExistingPublicApiKeepsTheFile() throws IOException {
        final DefaultConfiguration config = new DefaultConfiguration();
        final Path closed = Files.createFile(dir.resolve("a.log"));
        final Path next = Files.createFile(dir.resolve("b.log"));
        final DeleteAction delete = DeleteAction.createDeleteAction(
                dir.toString(),
                false,
                1,
                false,
                null,
                new PathCondition[] {IfFileName.createNameCondition("*.log", null)},
                null,
                config);
        delete.execute(skipping(delete, next));
        System.out.println("Pr4581Probe conditions: a.log=" + Files.exists(closed) + " b.log=" + Files.exists(next));
        assertFalse(Files.exists(closed), "closed file deleted");
        assertTrue(Files.exists(next), "kept file stays");
    }

    @Test
    void scriptDeleteThroughExistingPublicApiIgnoresTheScript() throws IOException {
        final DefaultConfiguration config = new DefaultConfiguration();
        config.initialize();
        final Path closed = Files.createFile(dir.resolve("a.log"));
        final Path next = Files.createFile(dir.resolve("b.log"));
        final ScriptCondition none = ScriptCondition.createCondition(new Script("none", "groovy", "[]"), config);
        final DeleteAction delete = DeleteAction.createDeleteAction(
                dir.toString(), false, 1, false, null, PathCondition.EMPTY_ARRAY, none, config);
        delete.execute();
        final boolean keptByScript = Files.exists(closed);
        delete.execute(skipping(delete, next));
        System.out.println("Pr4581Probe script: execute() keeps a.log=" + keptByScript
                + " · execute(visitor) keeps a.log=" + Files.exists(closed) + " b.log=" + Files.exists(next));
        assertTrue(keptByScript, "the script selects nothing, so execute() deletes nothing");
        assertFalse(Files.exists(closed), "execute(visitor) ignores the script and deletes every file it walks");
    }
}
