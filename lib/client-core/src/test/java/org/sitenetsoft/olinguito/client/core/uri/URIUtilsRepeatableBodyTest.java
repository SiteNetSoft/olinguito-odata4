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
package org.sitenetsoft.olinguito.client.core.uri;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.http.HttpClientFactory;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.client.api.http.WrappingHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.ODataClientFactory;
import org.sitenetsoft.olinguito.client.core.http.BasicAuthHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.http.DefaultHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.http.ProxyWrappingHttpClientFactory;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

/**
 * A request body must be repeatable whenever basic auth sits anywhere under the decorators,
 * so that the 401 challenge can be answered by sending the body again.
 */
class URIUtilsRepeatableBodyTest {

  private static final URI PROXY = URI.create("http://127.0.0.1:3128");

  private static ODataClient clientWith(final HttpClientFactory factory) {
    final ODataClient client = ODataClientFactory.getClient();
    client.getConfiguration().setHttpClientFactory(factory);
    return client;
  }

  /** A decorator such as the Quarkus bearer-token factory. */
  private static WrappingHttpClientFactory decorator(final HttpClientFactory wrapped) {
    return new WrappingHttpClientFactory() {
      @Override
      public HttpClientFactory getWrappedHttpClientFactory() {
        return wrapped;
      }

      @Override
      public ODataHttpClient create(final HttpMethod method, final URI uri) {
        return wrapped.create(method, uri);
      }

      @Override
      public void close(final ODataHttpClient httpClient) {
        wrapped.close(httpClient);
      }
    };
  }

  @Test
  void basicAuthDirectlyOrUnderOneLayerIsRepeatable() {
    final BasicAuthHttpClientFactory basic = new BasicAuthHttpClientFactory("user", "secret");
    assertTrue(URIUtils.shouldUseRepeatableHttpBodyEntry(clientWith(basic)));
    assertTrue(URIUtils.shouldUseRepeatableHttpBodyEntry(clientWith(new ProxyWrappingHttpClientFactory(PROXY, basic))));
  }

  @Test
  void basicAuthUnderTwoLayersIsRepeatable() {
    final HttpClientFactory bearerOverProxyOverBasic = decorator(
        new ProxyWrappingHttpClientFactory(PROXY, new BasicAuthHttpClientFactory("user", "secret")));
    assertTrue(URIUtils.shouldUseRepeatableHttpBodyEntry(clientWith(bearerOverProxyOverBasic)));
  }

  @Test
  void noBasicAuthAnywhereIsNotRepeatable() {
    assertFalse(URIUtils.shouldUseRepeatableHttpBodyEntry(clientWith(
        decorator(new ProxyWrappingHttpClientFactory(PROXY, new DefaultHttpClientFactory())))));
  }

  @Test
  void aFactoryWrappingItselfDoesNotLoop() {
    final WrappingHttpClientFactory[] self = new WrappingHttpClientFactory[1];
    self[0] = new WrappingHttpClientFactory() {
      @Override
      public HttpClientFactory getWrappedHttpClientFactory() {
        return self[0];
      }

      @Override
      public ODataHttpClient create(final HttpMethod method, final URI uri) {
        return null;
      }

      @Override
      public void close(final ODataHttpClient httpClient) {
        // nothing
      }
    };
    assertFalse(URIUtils.shouldUseRepeatableHttpBodyEntry(clientWith(self[0])));
  }
}
