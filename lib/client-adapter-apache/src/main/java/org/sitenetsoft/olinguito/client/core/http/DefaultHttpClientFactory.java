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
 * Copyright 2026 SiteNetSoft - Explicit connect/socket timeouts; credentials provider hook
 */
package org.sitenetsoft.olinguito.client.core.http;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

import org.apache.hc.client5.http.auth.CredentialsProvider;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.util.Timeout;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

/**
 * Builds Apache HttpClient 5 clients.
 * <p>
 * Defaults: TLS with the JDK trust store and host name verification (the HttpClient default),
 * redirects followed only within the same origin while a request carries {@code Authorization}
 * or {@code Cookie} (the HttpClient default redirect strategy), a {@value #DEFAULT_CONNECT_TIMEOUT_SECONDS}
 * second connect timeout and a {@value #DEFAULT_SOCKET_TIMEOUT_SECONDS} second socket (read) timeout.
 */
public class DefaultHttpClientFactory extends AbstractHttpClientFactory {

  /** Default TCP connect timeout, in seconds. */
  public static final int DEFAULT_CONNECT_TIMEOUT_SECONDS = 30;

  /** Default socket timeout (longest wait for response data), in seconds. */
  public static final int DEFAULT_SOCKET_TIMEOUT_SECONDS = 180;

  private volatile Duration connectTimeout = Duration.ofSeconds(DEFAULT_CONNECT_TIMEOUT_SECONDS);

  private volatile Duration socketTimeout = Duration.ofSeconds(DEFAULT_SOCKET_TIMEOUT_SECONDS);

  /**
   * Sets the TCP connect timeout of the clients created from now on.
   *
   * @param timeout a positive duration
   * @return this factory
   */
  public DefaultHttpClientFactory setConnectTimeout(final Duration timeout) {
    this.connectTimeout = requirePositive(timeout, "connect timeout");
    return this;
  }

  /**
   * Returns the TCP connect timeout.
   *
   * @return the connect timeout
   */
  public Duration getConnectTimeout() {
    return connectTimeout;
  }

  /**
   * Sets the socket timeout (longest wait for response data) of the clients created from now on.
   *
   * @param timeout a positive duration
   * @return this factory
   */
  public DefaultHttpClientFactory setSocketTimeout(final Duration timeout) {
    this.socketTimeout = requirePositive(timeout, "socket timeout");
    return this;
  }

  /**
   * Returns the socket timeout.
   *
   * @return the socket timeout
   */
  public Duration getSocketTimeout() {
    return socketTimeout;
  }

  private static Duration requirePositive(final Duration timeout, final String what) {
    Objects.requireNonNull(timeout, what);
    if (timeout.isNegative() || timeout.isZero()) {
      throw new IllegalArgumentException("The " + what + " must be positive; zero would mean no timeout");
    }
    return timeout;
  }

  /**
   * The origin of a request URI as an {@link HttpHost} with its effective port (443 for https, 80
   * for http when the URI names none), so that credentials scoped to it are not offered to another
   * port of the same host.
   *
   * @param uri the request URI
   * @return scheme, host and effective port
   */
  static HttpHost origin(final URI uri) {
    int port = uri.getPort();
    if (port == -1) {
      port = "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }
    return new HttpHost(uri.getScheme(), uri.getHost(), port);
  }

  /**
   * Returns the credentials for requests to the given URI, or {@code null} for none. Subclasses
   * scope credentials to the target origin, so they are never offered to another host.
   *
   * @param method the HTTP method
   * @param uri    the request URI
   * @return the credentials provider, or {@code null}
   */
  protected CredentialsProvider createCredentialsProvider(final HttpMethod method, final URI uri) {
    return null;
  }

  /**
   * Creates the builder of a client: user agent, timeouts and the credentials of
   * {@link #createCredentialsProvider}.
   *
   * @param method the HTTP method
   * @param uri    the request URI
   * @return the builder
   */
  protected HttpClientBuilder createBuilder(final HttpMethod method, final URI uri) {
    final ConnectionConfig connectionConfig = ConnectionConfig.custom()
        .setConnectTimeout(Timeout.of(connectTimeout))
        .setSocketTimeout(Timeout.of(socketTimeout))
        .build();
    final HttpClientBuilder builder = HttpClientBuilder.create()
        .setUserAgent(USER_AGENT)
        .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
            .setDefaultConnectionConfig(connectionConfig)
            .build());
    final CredentialsProvider credentials = createCredentialsProvider(method, uri);
    if (credentials != null) {
      builder.setDefaultCredentialsProvider(credentials);
    }
    return builder;
  }

  @Override
  public ODataHttpClient create(final HttpMethod method, final URI uri) {
    return new ApacheHttpClient(createBuilder(method, uri).build());
  }

  @Override
  public void close(final ODataHttpClient httpClient) {
    try {
      httpClient.close();
    } catch (java.io.IOException e) {
      // silently close
    }
  }
}
