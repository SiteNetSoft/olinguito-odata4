/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * Copyright 2026 SiteNetSoft
 */
package org.sitenetsoft.olinguito.server.core.deserializer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.commons.api.constants.Constantsv01;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntityType;
import org.sitenetsoft.olinguito.commons.api.edm.FullQualifiedName;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.deserializer.DeserializerException;
import org.sitenetsoft.olinguito.server.api.deserializer.ODataDeserializer;
import org.sitenetsoft.olinguito.server.core.deserializer.json.ODataJsonDeserializer;

/**
 * Hostile request bodies must end in a {@link DeserializerException} (a 400), never in a
 * {@link RuntimeException} or an {@link Error} (a 500, or a dead worker thread).
 */
class DeserializerRobustnessTest extends AbstractODataDeserializerTest {

  private static final OData odata = OData.newInstance();
  private static final String NS = " xmlns:atom=\"http://www.w3.org/2005/Atom\""
      + " xmlns:metadata=\"http://docs.oasis-open.org/odata/ns/metadata\""
      + " xmlns:data=\"http://docs.oasis-open.org/odata/ns/data\"";
  private static final String REL = "http://docs.oasis-open.org/odata/ns/related/";

  private static EdmEntityType type(final String name) {
    return edm.getEntityType(new FullQualifiedName(NAMESPACE, name));
  }

  private static ODataDeserializer xml() throws DeserializerException {
    return odata.createDeserializer(ContentType.APPLICATION_ATOM_XML, metadata);
  }

  private static ODataDeserializer json() throws DeserializerException {
    return odata.createDeserializer(ContentType.JSON, metadata);
  }

  private static ByteArrayInputStream bytes(final String body) {
    return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
  }

  /** Runs the action on a thread with a small stack, like a server worker thread, and returns what it threw. */
  private static Throwable onSmallStack(final ThrowingRunnable action) throws InterruptedException {
    final AtomicReference<Throwable> thrown = new AtomicReference<>();
    final Thread thread = new Thread(null, () -> {
      try {
        action.run();
      } catch (final Exception e) {
        thrown.set(e);
      }
    }, "small-stack", 512 * 1024);
    // errors such as StackOverflowError end the thread and arrive here
    thread.setUncaughtExceptionHandler((t, e) -> thrown.set(e));
    thread.start();
    thread.join(60_000);
    return thrown.get();
  }

  @FunctionalInterface
  private interface ThrowingRunnable {
    void run() throws Exception;
  }

  @Test
  void xmlLinkWithoutRel() {
    final String body = "<atom:entry" + NS + "><atom:link href=\"ESAllPrim(1)\"/></atom:entry>";
    assertThrows(DeserializerException.class, () -> xml().entity(bytes(body), type("ETTwoPrim")));
  }

  @Test
  void xmlNavigationLinkWithUnknownTitle() {
    final String body = "<atom:entry" + NS + "><atom:link rel=\"" + REL + "Unknown\" title=\"Unknown\""
        + " type=\"application/atom+xml;type=entry\"><metadata:inline><atom:entry/></metadata:inline>"
        + "</atom:link></atom:entry>";
    assertThrows(DeserializerException.class, () -> xml().entity(bytes(body), type("ETTwoPrim")));
  }

  @Test
  void xmlInvalidBaseUri() {
    final String body = "<atom:entry" + NS + " xml:base=\"http://a b\"></atom:entry>";
    assertThrows(DeserializerException.class, () -> xml().entity(bytes(body), type("ETTwoPrim")));
  }

  @Test
  void xmlEntityReferenceWithoutId() {
    final String body = "<metadata:ref" + NS + "/>";
    assertThrows(DeserializerException.class, () -> xml().entityReferences(bytes(body)));
  }

  @Test
  void xmlEntityExpansionIsNotPerformed() {
    final StringBuilder dtd = new StringBuilder("<!DOCTYPE atom:entry [<!ENTITY e0 \"lol\">");
    for (int i = 1; i < 12; i++) {
      dtd.append("<!ENTITY e").append(i).append(" \"")
          .append(("&e" + (i - 1) + ";").repeat(10)).append("\">");
    }
    dtd.append("]>");
    final String body = dtd + "<atom:entry" + NS + "><atom:content type=\"application/xml\"><metadata:properties>"
        + "<data:PropertyString>&e11;</data:PropertyString></metadata:properties></atom:content></atom:entry>";
    assertTimeoutPreemptively(Duration.ofSeconds(20), () ->
        assertThrows(DeserializerException.class, () -> xml().entity(bytes(body), type("ETTwoPrim"))));
  }

  /** Deep insert: ETTwoPrim -> NavPropertyETAllPrimOne -> ETAllPrim -> NavPropertyETTwoPrimOne -> ... */
  @Test
  void xmlDeeplyNestedInlineEntities() throws Exception {
    final int levels = 5_000;
    final StringBuilder body = new StringBuilder();
    for (int i = 0; i < levels; i++) {
      final String nav = i % 2 == 0 ? "NavPropertyETAllPrimOne" : "NavPropertyETTwoPrimOne";
      body.append(i == 0 ? "<atom:entry" + NS + ">" : "<atom:entry>")
          .append("<atom:link rel=\"").append(REL).append(nav).append("\" title=\"").append(nav)
          .append("\" type=\"application/atom+xml;type=entry\"><metadata:inline>");
    }
    body.append("<atom:entry/>");
    for (int i = 0; i < levels; i++) {
      body.append("</metadata:inline></atom:link></atom:entry>");
    }
    final String payload = body.toString();
    final Throwable thrown = onSmallStack(() -> xml().entity(bytes(payload), type("ETTwoPrim")));
    assertInstanceOf(DeserializerException.class, thrown);
    // the same key on every JDK (Java 25's parser has its own depth limit of 100)
    assertEquals(DeserializerException.MessageKeys.INVALID_PAYLOAD, ((DeserializerException) thrown).getMessageKey());
  }

  @Test
  void xmlModerateNestingStillWorks() {
    final StringBuilder body = new StringBuilder();
    final int levels = 20;
    for (int i = 0; i < levels; i++) {
      final String nav = i % 2 == 0 ? "NavPropertyETAllPrimOne" : "NavPropertyETTwoPrimOne";
      body.append(i == 0 ? "<atom:entry" + NS + ">" : "<atom:entry>")
          .append("<atom:link rel=\"").append(REL).append(nav).append("\" title=\"").append(nav)
          .append("\" type=\"application/atom+xml;type=entry\"><metadata:inline>");
    }
    body.append("<atom:entry/>");
    for (int i = 0; i < levels; i++) {
      body.append("</metadata:inline></atom:link></atom:entry>");
    }
    assertDoesNotThrow(() -> xml().entity(bytes(body.toString()), type("ETTwoPrim")));
  }

  @Test
  void jsonDeeplyNestedInlineEntities() throws Exception {
    final int levels = 2_000;
    final StringBuilder body = new StringBuilder();
    for (int i = 0; i < levels; i++) {
      final String nav = i % 2 == 0 ? "NavPropertyETAllPrimOne" : "NavPropertyETTwoPrimOne";
      body.append("{\"").append(nav).append("\":");
    }
    body.append("{}");
    body.append("}".repeat(levels));
    final String payload = body.toString();
    final Throwable thrown = onSmallStack(() -> json().entity(bytes(payload), type("ETTwoPrim")));
    assertInstanceOf(DeserializerException.class, thrown);
  }

  @Test
  void jsonDecimalWithHugeExponent() {
    final String body = "{\"PropertyDecimal\":1e999999999}";
    assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
      final DeserializerException e = assertThrows(DeserializerException.class,
          () -> json().entity(bytes(body), type("ETAllPrim")));
      assertEquals(DeserializerException.MessageKeys.INVALID_VALUE_FOR_PROPERTY, e.getMessageKey());
    });
  }

  /** OData 4.01 delta payload: a removed entity without its id was a NullPointerException. */
  @Test
  void jsonDeltaRemovedEntityWithoutId() {
    final String body = "{\"NavPropertyETAllPrimMany@delta\":[{\"@removed\":{\"reason\":\"deleted\"}}]}";
    final DeserializerException e = assertThrows(DeserializerException.class, () ->
        new ODataJsonDeserializer(ContentType.JSON, metadata, new Constantsv01())
            .entity(bytes(body), type("ETTwoPrim")));
    assertEquals(DeserializerException.MessageKeys.INVALID_PAYLOAD, e.getMessageKey());
  }

  /** An EDM provider failure is a server problem: it must not be turned into a 400 by the payload safety net. */
  @Test
  void edmProviderFailurePassesThroughJson() {
    final EdmEntityType failing = org.mockito.Mockito.mock(EdmEntityType.class, invocation -> {
      throw new org.sitenetsoft.olinguito.commons.api.edm.EdmException("provider failed");
    });
    assertThrows(org.sitenetsoft.olinguito.commons.api.edm.EdmException.class,
        () -> json().entity(bytes("{\"PropertyInt16\":1}"), failing));
  }

  @Test
  void edmProviderFailurePassesThroughXml() {
    final EdmEntityType failing = org.mockito.Mockito.mock(EdmEntityType.class, invocation -> {
      throw new org.sitenetsoft.olinguito.commons.api.edm.EdmException("provider failed");
    });
    final String body = "<atom:entry" + NS + "><atom:content type=\"application/xml\"><metadata:properties>"
        + "<data:PropertyInt16>1</data:PropertyInt16></metadata:properties></atom:content></atom:entry>";
    assertThrows(org.sitenetsoft.olinguito.commons.api.edm.EdmException.class,
        () -> xml().entity(bytes(body), failing));
  }
}
