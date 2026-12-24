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
 *
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): bearer token bound to the service-root origin
 * Copyright 2026 SiteNetSoft - Final review: per-client appliesTo
 */
package org.sitenetsoft.olinguito.client.adapter.quarkus.runtime;

import java.util.Optional;

/**
 * Supplies bearer tokens for OData clients.
 * <p>
 * When the application provides a CDI bean implementing this interface, the requests of the OData
 * clients produced by the extension carry {@code Authorization: Bearer <token>}, with the token
 * returned for that client's name, by these rules:
 * <ul>
 *   <li>When the client has a {@code quarkus.odata-client[.<name>].service-root}, only requests to
 *       the service root's origin (scheme, host and port) carry the token. A request to any other
 *       origin (a {@code nextLink}, a media link, any URI on another host) is sent without it, and
 *       the host is logged at DEBUG.</li>
 *   <li>Without a {@code service-root}, every request of the client carries the token.</li>
 *   <li>An {@code Authorization} header the caller sets on the request always wins and is sent as
 *       set, to any origin: it is the way to authenticate a cross-origin link on purpose.</li>
 * </ul>
 * The bean is asked on every request that gets the token and nothing is cached, so it may return
 * a fresh or rotated token each time; it is called concurrently from the threads sending requests.
 * Returning {@link Optional#empty()} sends the request without the header. Without such a bean no
 * header is added.
 * <p>
 * The bearer decorator wraps whatever {@code HttpClientFactory} the client otherwise uses
 * (the adapter default, a configured basic-auth or proxy factory, or a user-supplied
 * {@code HttpClientFactory} bean); it never replaces it.
 * <p>
 * The bean applies to every client unless {@link #appliesTo(String)} says otherwise. A client it
 * does not apply to gets no bearer decorator and is left exactly as configured, so one application
 * can mix bearer clients with clients that use basic authentication or another scheme.
 * <p>
 * Bearer and basic authentication are mutually exclusive per client: when this bean applies to a
 * client and {@code quarkus.odata-client[.<name>].basic-auth.enabled} is set for that client, the
 * application fails at start.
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

    /**
     * Tells whether this authenticator supplies the bearer token of the given client. It is asked
     * once per client, when the client is built and when it is validated at start, never per request.
     * Return {@code false} for clients that use another scheme, such as basic authentication.
     *
     * @param clientName the client name; {@link ODataClientNames#DEFAULT} for the unnamed client
     * @return {@code true} (the default) to send this authenticator's token on the client's requests
     */
    default boolean appliesTo(String clientName) {
        return true;
    }
}
