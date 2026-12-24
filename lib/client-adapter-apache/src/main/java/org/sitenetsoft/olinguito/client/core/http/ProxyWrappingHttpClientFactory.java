/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * Copyright 2026 SiteNetSoft - Migrate from deprecated DefaultHttpClient to HttpClientBuilder
 * Copyright 2026 SiteNetSoft - Return ODataHttpClient wrapping Apache HttpClient
 * Copyright 2026 SiteNetSoft - Upgraded Apache HttpComponents 4.x to 5.x
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): proxy credentials keep the origin credentials
 */
package org.sitenetsoft.olinguito.client.core.http;

import java.net.URI;

import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.Credentials;
import org.apache.hc.client5.http.auth.CredentialsProvider;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.core5.http.HttpHost;
import org.sitenetsoft.olinguito.client.api.http.HttpClientFactory;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.client.api.http.WrappingHttpClientFactory;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

/**
 * Implementation for working behind an HTTP proxy (possibly requiring authentication); requires another concrete
 * {@link HttpClientFactory} implementation acting as real HTTP client factory.
 */
public class ProxyWrappingHttpClientFactory implements WrappingHttpClientFactory {

  private final URI proxy;

  private final String proxyUsername;

  private final String proxyPassword;

  private final DefaultHttpClientFactory wrapped;

  public ProxyWrappingHttpClientFactory(final URI proxy) {
    this(proxy, null, null, new DefaultHttpClientFactory());
  }

  public ProxyWrappingHttpClientFactory(final URI proxy, final String proxyUsername, final String proxyPassword) {
    this(proxy, proxyUsername, proxyPassword, new DefaultHttpClientFactory());
  }

  public ProxyWrappingHttpClientFactory(final URI proxy, final DefaultHttpClientFactory wrapped) {
    this(proxy, null, null, wrapped);
  }

  public ProxyWrappingHttpClientFactory(final URI proxy,
          final String proxyUsername, final String proxyPassword, final DefaultHttpClientFactory wrapped) {

    this.proxy = proxy;
    this.proxyUsername = proxyUsername;
    this.proxyPassword = proxyPassword;
    this.wrapped = wrapped;
  }

  @Override
  public DefaultHttpClientFactory getWrappedHttpClientFactory() {
    return this.wrapped;
  }

  @Override
  public ODataHttpClient create(final HttpMethod method, final URI uri) {
    final HttpHost proxyHost = proxyHost();
    final HttpClientBuilder builder = wrapped.createBuilder(method, uri).setProxy(proxyHost);

    if (proxyUsername != null && proxyPassword != null) {
      builder.setDefaultCredentialsProvider(credentialsProvider(method, uri));
    }

    return new ApacheHttpClient(builder.build());
  }

  private HttpHost proxyHost() {
    return new HttpHost(proxy.getScheme(), proxy.getHost(), proxy.getPort());
  }

  /**
   * The proxy credentials, scoped to the proxy, together with the wrapped factory's own (origin)
   * credentials: setting only the proxy's would silently drop, for example, the basic-auth
   * credentials of a wrapped {@link BasicAuthHttpClientFactory}.
   */
  CredentialsProvider credentialsProvider(final HttpMethod method, final URI uri) {
    final BasicCredentialsProvider proxyCredentials = new BasicCredentialsProvider();
    proxyCredentials.setCredentials(new AuthScope(proxyHost()),
            new UsernamePasswordCredentials(proxyUsername, proxyPassword.toCharArray()));
    final CredentialsProvider originCredentials = wrapped.createCredentialsProvider(method, uri);
    if (originCredentials == null) {
      return proxyCredentials;
    }
    return (authScope, context) -> {
      final Credentials credentials = proxyCredentials.getCredentials(authScope, context);
      return credentials != null ? credentials : originCredentials.getCredentials(authScope, context);
    };
  }

  @Override
  public void close(final ODataHttpClient httpClient) {
    wrapped.close(httpClient);
  }

}
