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
package org.apache.log4j;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.apache.log4j.helpers.AppenderAttachableImpl;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CategoryLockSuggestionTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "getAllAppenders",
                "getAppender",
                "isAttached",
                "removeAllAppenders",
                "removeAppenderByRef",
                "removeAppenderByName"
            })
    void methodWaitsForCategoryMonitor(final String method) throws Exception {
        final Category category = new Logger("org.example.lock." + method);
        final ListAppender appender = new ListAppender();
        appender.setName("A");
        category.aai = new AppenderAttachableImpl();
        category.aai.addAppender(appender);
        final Consumer<Category> call = callFor(method, appender);
        final Thread caller = new Thread(() -> call.accept(category));
        synchronized (category) {
            caller.start();
            final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (caller.getState() != Thread.State.BLOCKED
                    && caller.getState() != Thread.State.TERMINATED
                    && System.nanoTime() < deadline) {
                Thread.yield();
            }
            assertEquals(Thread.State.BLOCKED, caller.getState(), method);
        }
        caller.join(5000);
    }

    private static Consumer<Category> callFor(final String method, final Appender appender) {
        switch (method) {
            case "getAllAppenders":
                return Category::getAllAppenders;
            case "getAppender":
                return c -> c.getAppender("A");
            case "isAttached":
                return c -> c.isAttached(appender);
            case "removeAllAppenders":
                return Category::removeAllAppenders;
            case "removeAppenderByRef":
                return c -> c.removeAppender(appender);
            default:
                return c -> c.removeAppender("A");
        }
    }
}
