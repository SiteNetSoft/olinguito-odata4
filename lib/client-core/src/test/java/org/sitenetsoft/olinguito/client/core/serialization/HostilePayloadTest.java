/*
 * Copyright 2026 SiteNetSoft
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sitenetsoft.olinguito.client.core.serialization;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.serialization.ODataDeserializerException;
import org.sitenetsoft.olinguito.client.core.ODataClientFactory;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlSchema;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;

/**
 * Payloads from the network are untrusted: deep JSON nesting fails as a parse error, never as a
 * stack overflow, and metadata XML cannot pull in external entities.
 */
class HostilePayloadTest {

  private static final ODataClient CLIENT = ODataClientFactory.getClient();

  private static InputStream utf8(final String text) {
    return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
  }

  /** An entity whose property {@code P} holds complex values nested {@code depth} levels deep. */
  private static String nestedEntity(final int depth) {
    return "{\"P\":" + "{\"a\":".repeat(depth) + "1" + "}".repeat(depth) + "}";
  }

  @Test
  void nestingBeyondTheLimitIsAParseError() {
    assertThrows(ODataDeserializerException.class, () -> CLIENT.getDeserializer(ContentType.JSON)
        .toEntity(utf8(nestedEntity(JsonDeserializer.MAX_NESTING_DEPTH + 10))));
  }

  @Test
  void nestingJustBelowTheLimitDoesNotOverflowAOneMegabyteStack() throws Exception {
    final AtomicReference<StackOverflowError> failure = new AtomicReference<>();
    final Thread worker = new Thread(null, () -> {
      try {
        CLIENT.getDeserializer(ContentType.JSON)
            .toEntity(utf8(nestedEntity(JsonDeserializer.MAX_NESTING_DEPTH - 2)));
      } catch (ODataDeserializerException e) {
        // a clean parse error is acceptable
      } catch (StackOverflowError e) {
        failure.set(e);
      }
    }, "deep-json", 1024L * 1024L);
    worker.start();
    worker.join();
    assertNull(failure.get(), () -> "deserialization failed with " + failure.get());
  }

  @Test
  void deeplyNestedJsonMetadataIsAParseError() {
    final String deep = "{\"$Version\":\"4.01\",\"x\":" + "[".repeat(JsonDeserializer.MAX_NESTING_DEPTH + 10)
        + "]".repeat(JsonDeserializer.MAX_NESTING_DEPTH + 10) + "}";
    final IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
        () -> CLIENT.getDeserializer(ContentType.APPLICATION_JSON).toJSONMetadata(utf8(deep)));
    assertTrue(String.valueOf(e.getCause()).contains("nesting depth"), String.valueOf(e.getCause()));
  }

  @Test
  void externalEntityInMetadataIsNotResolved(@TempDir final Path dir) throws Exception {
    final Path secret = dir.resolve("secret.txt");
    Files.writeString(secret, "MARKER-7f3a");
    final String xml = "<?xml version=\"1.0\"?>"
        + "<!DOCTYPE edmx:Edmx [<!ENTITY xxe SYSTEM \"" + secret.toUri() + "\">]>"
        + "<edmx:Edmx Version=\"4.0\" xmlns:edmx=\"http://docs.oasis-open.org/odata/ns/edmx\">"
        + "<edmx:DataServices><Schema Namespace=\"&xxe;\" xmlns=\"http://docs.oasis-open.org/odata/ns/edm\"/>"
        + "</edmx:DataServices></edmx:Edmx>";

    final List<CsdlSchema> schemas;
    try {
      schemas = CLIENT.getDeserializer(ContentType.APPLICATION_XML).fetchTermDefinitionSchema(List.of(utf8(xml)));
    } catch (RuntimeException e) {
      assertFalse(String.valueOf(e).contains("MARKER-7f3a"), String.valueOf(e));
      return;
    }
    for (CsdlSchema schema : schemas) {
      assertFalse(String.valueOf(schema.getNamespace()).contains("MARKER-7f3a"),
          "the external entity was resolved into the schema namespace");
    }
  }
}
