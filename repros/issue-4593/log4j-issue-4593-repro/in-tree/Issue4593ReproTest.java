/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements. See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to you under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.logging.log4j.core.issue4593;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.spi.AbstractLoggerAdapter;
import org.junit.jupiter.api.Test;

class Issue4593ReproTest {

    static final class Adapter extends AbstractLoggerAdapter<Object> {
        private final LoggerContext context;

        Adapter(final LoggerContext context) {
            this.context = context;
        }

        @Override
        protected Object newLogger(final String name, final org.apache.logging.log4j.spi.LoggerContext ctx) {
            return new Object();
        }

        @Override
        protected org.apache.logging.log4j.spi.LoggerContext getContext() {
            return context;
        }
    }

    @Test
    void closeRemovesShutdownListener() {
        final LoggerContext context = new LoggerContext("issue4593");
        context.start();
        try {
            final Adapter adapter = new Adapter(context);
            adapter.getLogger("test");
            assertTrue(context.getListeners().contains(adapter), "registered after first use");
            adapter.close();
            assertFalse(context.getListeners().contains(adapter), "still registered after close()");
        } finally {
            context.stop();
        }
    }
}
