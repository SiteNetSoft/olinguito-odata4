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
package org.sitenetsoft.olinguito.client.adapter.quarkus.runtime;

import java.util.Optional;

/**
 * Supplies bearer tokens for OData clients.
 * <p>
 * When the application provides a CDI bean implementing this interface, every request of every
 * OData client produced by the extension carries {@code Authorization: Bearer <token>}, with the
 * token returned for that client's name. The bean is asked on every request and nothing is
 * cached, so it may return a fresh or rotated token each time. Returning {@link Optional#empty()}
 * sends the request without the header. Without such a bean no header is added.
 * <p>
 * The bearer decorator wraps whatever {@code HttpClientFactory} the client otherwise uses
 * (the adapter default, a configured basic-auth or proxy factory, or a user-supplied
 * {@code HttpClientFactory} bean); it never replaces it.
 * <p>
 * Bearer and basic authentication are mutually exclusive per client: when this bean exists and
 * {@code quarkus.odata-client[.<name>].basic-auth.enabled} is set for a client, the application
 * fails at start.
 */
public interface ODataClientAuthenticator {

    /**
     * Returns the bearer token to send on a request of the given client.
     *
     * @param clientName the client name; {@link ODataClientNames#DEFAULT} for the unnamed client
     * @return the token without the {@code Bearer } prefix, or empty to send no
     *         {@code Authorization} header
     */
    Optional<String> bearerToken(String clientName);
}
