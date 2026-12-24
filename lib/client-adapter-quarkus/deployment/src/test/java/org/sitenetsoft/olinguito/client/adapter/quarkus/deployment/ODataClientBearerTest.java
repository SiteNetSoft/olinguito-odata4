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
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): configured service root; other-origin test
 */
package org.sitenetsoft.olinguito.client.adapter.quarkus.deployment;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.core5.http.message.BasicHeader;

import io.quarkus.test.QuarkusUnitTest;

import org.eclipse.microprofile.config.ConfigProvider;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientAuthenticator;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientNames;
import org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.communication.response.ODataRetrieveResponse;
import org.sitenetsoft.olinguito.client.api.domain.ClientServiceDocument;
import org.sitenetsoft.olinguito.client.core.http.DefaultHttpClientFactory;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A CDI bean implementing {@link ODataClientAuthenticator} adds {@code Authorization: Bearer}
 * to every request of the client, on top of a user-supplied {@code HttpClientFactory} bean,
 * and the service root is taken from run-time configuration.
 */
class ODataClientBearerTest {

    private static final String SEEN_AUTHORIZATION = "X-Seen-Authorization";
    private static final String SEEN_USER_FACTORY = "X-Seen-User-Factory";

    private static HttpServer stub;

    private static final String SERVICE_ROOT = startStub() + "/odata";

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar
                    .addClasses(TokenAuthenticator.class, UserHttpClientFactory.class))
            .overrideRuntimeConfigKey("quarkus.odata-client.service-root", SERVICE_ROOT);

    @Inject
    ODataClient client;

    @Inject
    EdmEnabledODataClient edmClient;

    @Inject
    TokenAuthenticator authenticator;

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    /**
     * The configured service root: the bearer token goes only to its origin. (The static
     * {@code SERVICE_ROOT} of this class loader may point at the second stub.)
     */
    private static String configuredServiceRoot() {
        return ConfigProvider.getConfig().getValue("quarkus.odata-client.service-root", String.class);
    }

    @Test
    void bearerTokenIsSentOnEveryRequest() {
        ODataRetrieveResponse<ClientServiceDocument> response = client.getRetrieveRequestFactory()
                .getServiceDocumentRequest(configuredServiceRoot()).execute();

        assertEquals(200, response.getStatusCode());
        assertEquals(List.of("Bearer tok-123"), List.copyOf(response.getHeader(SEEN_AUTHORIZATION)));

        int callsBefore = authenticator.calls();
        client.getRetrieveRequestFactory().getServiceDocumentRequest(configuredServiceRoot()).execute();
        assertEquals(callsBefore + 1, authenticator.calls(),
                "the authenticator is asked for a token on every request, nothing is cached");
    }

    @Test
    void userHttpClientFactoryIsKeptUnderTheBearerDecorator() {
        ODataRetrieveResponse<ClientServiceDocument> response = client.getRetrieveRequestFactory()
                .getServiceDocumentRequest(configuredServiceRoot()).execute();

        assertEquals(List.of("yes"), List.copyOf(response.getHeader(SEEN_USER_FACTORY)),
                "the user-supplied HttpClientFactory still builds the HTTP client");
        assertEquals(List.of("Bearer tok-123"), List.copyOf(response.getHeader(SEEN_AUTHORIZATION)));
    }

    @Test
    void bearerTokenIsNotSentToAnotherOrigin() throws IOException {
        // Another stub, on another port: another origin than the configured service root
        HttpServer other = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        other.createContext("/", ODataClientBearerTest::serviceDocument);
        other.start();
        try {
            ODataRetrieveResponse<ClientServiceDocument> response = client.getRetrieveRequestFactory()
                    .getServiceDocumentRequest("http://127.0.0.1:" + other.getAddress().getPort() + "/odata")
                    .execute();

            assertEquals(List.of("<none>"), List.copyOf(response.getHeader(SEEN_AUTHORIZATION)),
                    "the token belongs to the configured service root's origin");
        } finally {
            other.stop(0);
        }
    }

    @Test
    void serviceRootIsRuntime() {
        // Only the run-time configuration points at the stub; the bean follows it.
        assertEquals(ConfigProvider.getConfig().getValue("quarkus.odata-client.service-root", String.class),
                edmClient.getServiceRoot());
        assertTrue(edmClient.getServiceRoot().startsWith("http://127.0.0.1:"), edmClient.getServiceRoot());

        ODataRetrieveResponse<ClientServiceDocument> response = edmClient.getRetrieveRequestFactory()
                .getServiceDocumentRequest(edmClient.getServiceRoot()).execute();
        assertEquals(List.of("Bearer tok-123"), List.copyOf(response.getHeader(SEEN_AUTHORIZATION)));
    }

    /**
     * Supplies the bearer token for the default client.
     */
    @ApplicationScoped
    public static class TokenAuthenticator implements ODataClientAuthenticator {

        private final AtomicInteger calls = new AtomicInteger();

        int calls() {
            return calls.get();
        }

        @Override
        public Optional<String> bearerToken(String clientName) {
            calls.incrementAndGet();
            return ODataClientNames.isDefault(clientName) ? Optional.of("tok-123") : Optional.empty();
        }
    }

    /**
     * A user-supplied factory that marks every request it builds.
     */
    @ApplicationScoped
    public static class UserHttpClientFactory extends DefaultHttpClientFactory {

        @Override
        protected HttpClientBuilder createBuilder(HttpMethod method, URI uri) {
            return super.createBuilder(method, uri)
                    .setDefaultHeaders(List.of(new BasicHeader("X-User-Factory", "yes")));
        }
    }

    /**
     * Starts a stub OData service on a free port that echoes the request headers under test.
     * The stub runs on daemon threads so it never keeps the test JVM alive. QuarkusUnitTest
     * loads this class a second time in the application class loader, which starts a second,
     * identical stub; the application is configured with the first one's address.
     */
    private static String startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread thread = new Thread(r, "odata-stub");
                thread.setDaemon(true);
                return thread;
            }));
            server.createContext("/", ODataClientBearerTest::serviceDocument);
            server.start();
            stub = server;
            return "http://127.0.0.1:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void serviceDocument(HttpExchange exchange) throws IOException {
        echo(exchange, "Authorization", SEEN_AUTHORIZATION);
        echo(exchange, "X-User-Factory", SEEN_USER_FACTORY);
        byte[] body = "{\"@odata.context\":\"$metadata\",\"value\":[]}".getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json;odata.metadata=minimal");
        exchange.getResponseHeaders().add("OData-Version", "4.0");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static void echo(HttpExchange exchange, String requestHeader, String responseHeader) {
        Collection<String> values = exchange.getRequestHeaders().get(requestHeader);
        exchange.getResponseHeaders().put(responseHeader,
                values == null ? List.of("<none>") : List.copyOf(values));
    }
}
