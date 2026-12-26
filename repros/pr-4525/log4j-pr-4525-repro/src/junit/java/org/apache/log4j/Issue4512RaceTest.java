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
package org.apache.log4j;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.log4j.helpers.AppenderAttachableImpl;
import org.junit.jupiter.api.Test;

class Issue4512RaceTest {

    private static final long RUN_MS = Long.getLong("issue4512.ms", 5000L);

    @Test
    void removeAppenderRacesRemoveAllAppenders() throws Exception {
        final Category category = Logger.getLogger("issue4512.race");
        final Appender appender = new CustomNoopAppender();
        appender.setName("A");
        final AtomicBoolean stop = new AtomicBoolean();
        final AtomicLong npes = new AtomicLong();
        final AtomicLong calls = new AtomicLong();
        final AtomicReference<Throwable> first = new AtomicReference<>();

        final Thread remover = new Thread(() -> {
            while (!stop.get()) {
                try {
                    category.removeAppender(appender);
                } catch (final NullPointerException e) {
                    npes.incrementAndGet();
                    first.compareAndSet(null, e);
                }
                calls.incrementAndGet();
            }
        });
        final Thread resetter = new Thread(() -> {
            while (!stop.get()) {
                synchronized (category) {
                    if (category.aai == null) {
                        category.aai = new AppenderAttachableImpl();
                    }
                    category.aai.addAppender(appender);
                }
                category.removeAllAppenders();
            }
        });
        remover.start();
        resetter.start();
        Thread.sleep(RUN_MS);
        stop.set(true);
        remover.join();
        resetter.join();
        System.out.println("issue4512: " + npes.get() + " NPE in " + calls.get() + " removeAppender calls");
        if (first.get() != null) {
            first.get().printStackTrace(System.out);
        }
        assertEquals(0, npes.get(), "NullPointerException from Category.removeAppender racing removeAllAppenders");
    }
}
