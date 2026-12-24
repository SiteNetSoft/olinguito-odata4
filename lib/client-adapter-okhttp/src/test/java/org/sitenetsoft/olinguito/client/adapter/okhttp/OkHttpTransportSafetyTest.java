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
package org.sitenetsoft.olinguito.client.adapter.okhttp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.net.Authenticator;
import java.net.URI;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.client.api.http.HttpClientFactory;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpRequest;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpResponse;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;

/**
 * Credentials never follow a redirect to another origin, and no factory installs JVM-wide
 * credentials.
 */
class OkHttpTransportSafetyTest {

  private MockWebServer origin;
  private MockWebServer other;

  @BeforeEach
  void setUp() throws IOException {
    origin = new MockWebServer();
    origin.start();
    other = new MockWebServer();
    other.start();
  }

  @AfterEach
  void tearDown() throws IOException {
    origin.close();
    other.close();
  }

  private RecordedRequest redirectToOther(final HttpClientFactory factory, final String authorization)
      throws Exception {
    origin.enqueue(new MockResponse.Builder().code(302)
        .addHeader("Location", other.url("/steal").toString()).build());
    other.enqueue(new MockResponse.Builder().code(200).body("ok").build());

    final URI uri = origin.url("/odata/People").uri();
    try (ODataHttpClient client = factory.create(HttpMethod.GET, uri)) {
      final ODataHttpRequest request = new OkHttpUriRequestFactory().create(HttpMethod.GET, uri);
      if (authorization != null) {
        request.addHeader("Authorization", authorization);
      }
      try (ODataHttpResponse response = client.execute(request)) {
        assertEquals(200, response.getStatusCode());
      }
    }
    return other.takeRequest();
  }

  @Test
  void bearerHeaderIsDroppedOnACrossOriginRedirect() throws Exception {
    final RecordedRequest atOther = redirectToOther(new OkHttpClientFactory(), "Bearer tok-123");
    assertNull(atOther.getHeaders().get("Authorization"));
    assertEquals("Bearer tok-123", origin.takeRequest().getHeaders().get("Authorization"));
  }

  @Test
  void basicAuthIsDroppedOnACrossOriginRedirect() throws Exception {
    final RecordedRequest atOther = redirectToOther(new OkHttpBasicAuthClientFactory("user", "secret"), null);
    assertNull(atOther.getHeaders().get("Authorization"));
  }

  @Test
  @SuppressWarnings("deprecation")
  void ntlmFactoryInstallsNoJvmWideAuthenticator() throws Exception {
    final Authenticator before = Authenticator.getDefault();
    try {
      for (int i = 0; i < 25; i++) {
        origin.enqueue(new MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "NTLM").build());
      }
      final OkHttpNTLMAuthClientFactory factory = new OkHttpNTLMAuthClientFactory("user", "secret", "ws", "DOMAIN");
      final URI uri = origin.url("/odata").uri();
      try (ODataHttpClient client = factory.create(HttpMethod.GET, uri);
          ODataHttpResponse response = client.execute(new OkHttpUriRequestFactory().create(HttpMethod.GET, uri))) {
        assertEquals(401, response.getStatusCode());
      }
      assertEquals(before, Authenticator.getDefault(), "a JVM-wide java.net.Authenticator was installed");
      assertEquals(1, origin.getRequestCount(), "the unchanged request was sent again");
    } finally {
      Authenticator.setDefault(before);
    }
  }
}
