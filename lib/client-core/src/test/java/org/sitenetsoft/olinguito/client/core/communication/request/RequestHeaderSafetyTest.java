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
package org.sitenetsoft.olinguito.client.core.communication.request;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.communication.request.retrieve.ODataEntityRequest;
import org.sitenetsoft.olinguito.client.core.ODataClientFactory;
import org.sitenetsoft.olinguito.client.core.communication.header.ODataHeadersImpl;
import org.sitenetsoft.olinguito.commons.api.edm.Edm;

/**
 * Header values cannot inject lines, credentials never reach a debug log, and an EDM-enabled
 * client only sends requests to URIs under its service root.
 */
class RequestHeaderSafetyTest {

  private static final URI ENTITY = URI.create("http://127.0.0.1:1/odata/People(1)");

  @Test
  void headerValueWithALineBreakIsRejected() {
    final ODataHeadersImpl headers = new ODataHeadersImpl();
    assertThrows(IllegalArgumentException.class,
        () -> headers.setHeader("X-Tag", "a\r\nX-Injected: 1"));
    assertThrows(IllegalArgumentException.class, () -> headers.setHeader("X-Tag", "a\nb"));
    assertThrows(IllegalArgumentException.class, () -> headers.setHeader("X-Tag", "a\u0000b"));
    assertThrows(IllegalArgumentException.class, () -> headers.setHeader("X Tag", "a"));
    assertThrows(IllegalArgumentException.class, () -> headers.setHeader("X-Tag:", "a"));
    assertThrows(IllegalArgumentException.class, () -> headers.setHeader("", "a"));

    headers.setHeader("X-Tag", "W/\"1\", text\twith tab");
    assertEquals("W/\"1\", text\twith tab", headers.getHeader("x-tag"));
  }

  @Test
  void customHeaderCannotInjectIntoABatchPart() {
    final ODataClient client = ODataClientFactory.getClient();
    final ODataEntityRequest<?> request = client.getRetrieveRequestFactory().getEntityRequest(ENTITY);
    assertThrows(IllegalArgumentException.class,
        () -> request.addCustomHeader("X-Tag", "v\r\n\r\nGET http://127.0.0.1:1/odata/Secrets HTTP/1.1"));
    assertThrows(IllegalArgumentException.class, () -> request.setIfMatch("\"1\"\r\nX-Injected: 1"));

    request.addCustomHeader("X-Tag", "plain");
    final String serialized = new String(((AbstractODataRequest) request).toByteArray(), StandardCharsets.UTF_8);
    assertTrue(serialized.contains("X-Tag: plain\r\n"), serialized);
  }

  @Test
  void credentialHeadersAreRedactedInLogs() {
    assertEquals("<redacted>", AbstractODataRequest.loggableHeaderValue("Authorization", "Bearer tok"));
    assertEquals("<redacted>", AbstractODataRequest.loggableHeaderValue("authorization", "Basic dTpw"));
    assertEquals("<redacted>", AbstractODataRequest.loggableHeaderValue("Proxy-Authorization", "Basic dTpw"));
    assertEquals("<redacted>", AbstractODataRequest.loggableHeaderValue("Cookie", "SESSION=1"));
    assertEquals("application/json", AbstractODataRequest.loggableHeaderValue("Accept", "application/json"));
  }

  @Test
  void serviceRootMatchStopsAtASegmentBoundary() {
    assertTrue(AbstractRequest.isUnderServiceRoot("https://svc.example.com", "https://svc.example.com"));
    assertTrue(AbstractRequest.isUnderServiceRoot("https://svc.example.com/People", "https://svc.example.com"));
    assertTrue(AbstractRequest.isUnderServiceRoot("https://h/odata/$metadata", "https://h/odata"));
    assertTrue(AbstractRequest.isUnderServiceRoot("https://h/odata?$format=json", "https://h/odata"));
    assertTrue(AbstractRequest.isUnderServiceRoot("https://h/odata/People", "https://h/odata/"));

    assertFalse(AbstractRequest.isUnderServiceRoot(
        "https://svc.example.com.other.test/People", "https://svc.example.com"), "another host");
    assertFalse(AbstractRequest.isUnderServiceRoot("https://svc.example.com:8443/x", "https://svc.example.com:84"),
        "another port");
    assertFalse(AbstractRequest.isUnderServiceRoot("https://h/odata-admin/Users", "https://h/odata"),
        "another service");
    assertFalse(AbstractRequest.isUnderServiceRoot("https://h/odata", null));
  }

  @Test
  void edmEnabledClientRefusesAUriOutsideItsServiceRoot() {
    final EdmEnabledODataClient client =
        ODataClientFactory.getEdmEnabledClient("http://127.0.0.1:1/odata", mock(Edm.class), null);
    final RuntimeException e = assertThrows(RuntimeException.class, () -> client.getRetrieveRequestFactory()
        .getRawRequest(URI.create("http://127.0.0.1:1/odata-admin/Users")).execute());
    assertTrue(hasCauseMessage(e, "does not match the configured service root"), String.valueOf(e));
  }

  private static boolean hasCauseMessage(final Throwable thrown, final String text) {
    for (Throwable t = thrown; t != null; t = t.getCause()) {
      if (t.getMessage() != null && t.getMessage().contains(text)) {
        return true;
      }
    }
    return false;
  }
}
