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
 * Copyright 2026 SiteNetSoft - OkHttp NTLM Auth client factory
 * Copyright 2026 SiteNetSoft - Use Locale.ROOT for case conversion
 * Copyright 2026 SiteNetSoft - Deprecated; no longer installs a JVM-wide java.net.Authenticator
 */
package org.sitenetsoft.olinguito.client.adapter.okhttp;

import okhttp3.Authenticator;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link OkHttpClientFactory} for servers asking for NTLM authentication.
 * <p>
 * OkHttp has no NTLM engine, and this factory never authenticated: it installed the credentials
 * as the JVM-wide {@link java.net.Authenticator} (which OkHttp does not consult, but which hands
 * the user name and password to any host that challenges any JDK HTTP client in the same JVM,
 * including with Basic authentication) and then retried the request unchanged. It now answers
 * an NTLM challenge with no credentials, so the caller receives the {@code 401}.
 *
 * @deprecated NTLM is not supported by the OkHttp adapter; use the Apache adapter's
 *             {@code NTLMAuthHttpClientFactory}.
 */
@Deprecated(since = "5.0.1")
public class OkHttpNTLMAuthClientFactory extends OkHttpClientFactory {

  private static final Logger LOG = LoggerFactory.getLogger(OkHttpNTLMAuthClientFactory.class);

  /**
   * Kept for source compatibility; the credentials are not used.
   *
   * @param username    ignored
   * @param password    ignored
   * @param workstation ignored
   * @param domain      ignored
   */
  public OkHttpNTLMAuthClientFactory(final String username, final String password,
      final String workstation, final String domain) {
    super();
  }

  @Override
  protected void configureBuilder(final OkHttpClient.Builder builder) {
    super.configureBuilder(builder);
    builder.authenticator(new NTLMAuthenticator());
  }

  /**
   * Declines every challenge: OkHttp cannot perform the NTLM handshake.
   */
  private static final class NTLMAuthenticator implements Authenticator {

    @Override
    public Request authenticate(final Route route, final Response response) {
      LOG.warn("NTLM authentication is not supported by the OkHttp adapter; returning HTTP {} for {}",
          response.code(), response.request().url().host());
      return null;
    }
  }
}
