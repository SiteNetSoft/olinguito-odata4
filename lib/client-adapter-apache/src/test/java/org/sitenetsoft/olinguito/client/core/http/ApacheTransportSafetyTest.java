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
package org.sitenetsoft.olinguito.client.core.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.CredentialsProvider;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.core5.http.HttpHost;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.client.api.http.HttpClientException;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpRequest;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpResponse;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Credentials stay with the origin they were meant for, timeouts are set by default and the
 * User-Agent carries the real library version.
 */
class ApacheTransportSafetyTest {

  private final List<HttpServer> servers = new CopyOnWriteArrayList<>();

  /** The {@code Authorization} header of each request a server saw, or {@code <none>}. */
  private final List<String> seenByOrigin = new CopyOnWriteArrayList<>();
  private final List<String> seenByOther = new CopyOnWriteArrayList<>();

  @AfterEach
  void stopServers() {
    servers.forEach(server -> server.stop(0));
  }

  private HttpServer start() throws IOException {
    final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.start();
    servers.add(server);
    return server;
  }

  private static URI uri(final HttpServer server, final String path) {
    return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
  }

  private static void respond(final HttpExchange exchange, final int status, final String location)
      throws IOException {
    if (location != null) {
      exchange.getResponseHeaders().add("Location", location);
    }
    exchange.sendResponseHeaders(status, -1);
    exchange.close();
  }

  private static String authorization(final HttpExchange exchange) {
    final String value = exchange.getRequestHeaders().getFirst("Authorization");
    return value == null ? "<none>" : value;
  }

  private static ODataHttpResponse get(final URI target, final String authorization) {
    final ODataHttpClient client = new DefaultHttpClientFactory().create(HttpMethod.GET, target);
    final ODataHttpRequest request = new DefaultHttpUriRequestFactory().create(HttpMethod.GET, target);
    request.addHeader("Authorization", authorization);
    return client.execute(request);
  }

  @Test
  void authorizationIsNotForwardedToAnotherOriginOnRedirect() throws Exception {
    final HttpServer other = start();
    other.createContext("/", exchange -> {
      seenByOther.add(authorization(exchange));
      respond(exchange, 200, null);
    });
    final HttpServer origin = start();
    origin.createContext("/", exchange -> {
      seenByOrigin.add(authorization(exchange));
      respond(exchange, 302, uri(other, "/steal").toString());
    });

    try (ODataHttpResponse response = get(uri(origin, "/odata/People"), "Bearer tok-123")) {
      assertEquals(302, response.getStatusCode(), "the cross-origin redirect is handed back, not followed");
    }
    assertEquals(List.of("Bearer tok-123"), seenByOrigin);
    assertTrue(seenByOther.isEmpty(), "the other origin received " + seenByOther);
  }

  @Test
  void sameOriginRedirectKeepsAuthorization() throws Exception {
    final HttpServer origin = start();
    origin.createContext("/old", exchange -> respond(exchange, 302, "/new"));
    origin.createContext("/new", exchange -> {
      seenByOrigin.add(authorization(exchange));
      respond(exchange, 200, null);
    });

    try (ODataHttpResponse response = get(uri(origin, "/old"), "Bearer tok-123")) {
      assertEquals(200, response.getStatusCode());
    }
    assertEquals(List.of("Bearer tok-123"), seenByOrigin);
  }

  @Test
  void basicAndNtlmCredentialsAreScopedToTheRequestOrigin() {
    final URI target = URI.create("https://svc.example.com/odata");
    final AuthScope sameOrigin = new AuthScope(new HttpHost("https", "svc.example.com", 443));
    final AuthScope otherHost = new AuthScope(new HttpHost("https", "other.example.net", 443));
    final AuthScope otherPort = new AuthScope(new HttpHost("https", "svc.example.com", 8443));

    final CredentialsProvider basic = new BasicAuthHttpClientFactory("user", "secret")
        .createCredentialsProvider(HttpMethod.GET, target);
    assertNotNull(basic.getCredentials(sameOrigin, null));
    assertNull(basic.getCredentials(otherHost, null));
    assertNull(basic.getCredentials(otherPort, null), "a URI without a port means 443, not any port");

    final CredentialsProvider ntlm = new NTLMAuthHttpClientFactory("user", "secret", "ws", "DOMAIN")
        .createCredentialsProvider(HttpMethod.GET, target);
    assertNotNull(ntlm.getCredentials(sameOrigin, null));
    assertNull(ntlm.getCredentials(otherHost, null), "NTLM credentials are offered to any host");
    assertNull(ntlm.getCredentials(otherPort, null), "a URI without a port means 443, not any port");
  }

  @Test
  void proxyCredentialsDoNotDropTheOriginCredentials() {
    final URI target = URI.create("https://svc.example.com/odata");
    final ProxyWrappingHttpClientFactory factory = new ProxyWrappingHttpClientFactory(
        URI.create("http://127.0.0.1:3128"), "proxy-user", "proxy-secret",
        new BasicAuthHttpClientFactory("user", "secret"));

    final CredentialsProvider credentials = factory.credentialsProvider(HttpMethod.GET, target);

    final UsernamePasswordCredentials atProxy = (UsernamePasswordCredentials) credentials.getCredentials(
        new AuthScope(new HttpHost("http", "127.0.0.1", 3128)), null);
    final UsernamePasswordCredentials atOrigin = (UsernamePasswordCredentials) credentials.getCredentials(
        new AuthScope(new HttpHost("https", "svc.example.com", 443)), null);
    assertEquals("proxy-user", atProxy.getUserName());
    assertEquals("user", atOrigin.getUserName());
    assertNull(credentials.getCredentials(new AuthScope(new HttpHost("https", "other.example.net", 443)), null));
  }

  @Test
  void timeoutsAreSetByDefault() {
    final DefaultHttpClientFactory factory = new DefaultHttpClientFactory();
    assertEquals(Duration.ofSeconds(30), factory.getConnectTimeout());
    assertEquals(Duration.ofSeconds(180), factory.getSocketTimeout());
    assertThrows(IllegalArgumentException.class, () -> factory.setSocketTimeout(Duration.ZERO));
    assertThrows(IllegalArgumentException.class, () -> factory.setConnectTimeout(Duration.ofSeconds(-1)));
    assertSame(factory, factory.setConnectTimeout(Duration.ofSeconds(5)));
  }

  @Test
  void socketTimeoutStopsAServerThatNeverAnswers() throws Exception {
    try (ServerSocket silent = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
      final Thread acceptor = new Thread(() -> {
        try (Socket ignored = silent.accept()) {
          Thread.sleep(30_000);
        } catch (IOException | InterruptedException e) {
          // test over
        }
      });
      acceptor.setDaemon(true);
      acceptor.start();

      final URI target = URI.create("http://127.0.0.1:" + silent.getLocalPort() + "/odata");
      final DefaultHttpClientFactory factory = new DefaultHttpClientFactory()
          .setSocketTimeout(Duration.ofMillis(500));
      final ODataHttpClient client = factory.create(HttpMethod.GET, target);
      final ODataHttpRequest request = new DefaultHttpUriRequestFactory().create(HttpMethod.GET, target);

      final long start = System.nanoTime();
      assertThrows(HttpClientException.class, () -> client.execute(request));
      final long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;
      assertTrue(elapsedMillis < 10_000L, "took " + elapsedMillis + " ms");
      acceptor.interrupt();
    }
  }

  @Test
  void userAgentCarriesTheResolvedVersion() {
    assertTrue(AbstractHttpClientFactory.USER_AGENT.startsWith("Apache-Olingo/"), AbstractHttpClientFactory.USER_AGENT);
    assertFalse(AbstractHttpClientFactory.USER_AGENT.contains("${"), AbstractHttpClientFactory.USER_AGENT);
    assertFalse(AbstractHttpClientFactory.USER_AGENT.contains("null"), AbstractHttpClientFactory.USER_AGENT);
  }
}
