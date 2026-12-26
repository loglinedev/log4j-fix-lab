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
package org.apache.logging.log4j.util.java9;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import org.apache.logging.log4j.message.ObjectMessage;
import org.junit.jupiter.api.Test;

class SerializationUtilJava9IT {

    static final class Payload implements Serializable {
        private static final long serialVersionUID = 1L;
    }

    @Test
    void readWrappedObjectUsesObjectInputFilterOfOuterStream() throws Exception {
        final ByteArrayOutputStream bout = new ByteArrayOutputStream();
        try (final ObjectOutputStream out = new ObjectOutputStream(bout)) {
            out.writeObject(new ObjectMessage(new Payload()));
        }
        final ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bout.toByteArray()));
        final Class<?> filterClass = Class.forName("java.io.ObjectInputFilter");
        final Object filter = Class.forName("java.io.ObjectInputFilter$Config")
                .getMethod("createFilter", String.class)
                .invoke(null, "!" + Payload.class.getName());
        ObjectInputStream.class.getMethod("setObjectInputFilter", filterClass).invoke(in, filter);
        assertThatThrownBy(() -> ((ObjectMessage) in.readObject()).getParameter())
                .isInstanceOf(InvalidClassException.class);
    }
}
