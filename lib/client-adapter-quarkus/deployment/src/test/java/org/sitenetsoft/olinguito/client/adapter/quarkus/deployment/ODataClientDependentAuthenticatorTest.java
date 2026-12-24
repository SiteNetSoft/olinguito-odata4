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
package org.sitenetsoft.olinguito.client.adapter.quarkus.deployment;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.quarkus.test.QuarkusUnitTest;

import org.eclipse.microprofile.config.ConfigProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientAuthenticator;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.communication.response.ODataRetrieveResponse;
import org.sitenetsoft.olinguito.client.api.domain.ClientServiceDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The start-up validation of the clients looks up the {@link ODataClientAuthenticator} bean; the
 * {@code @Dependent} instance created only for that check is destroyed again, before any request,
 * and the client then works with an instance of its own.
 */
class ODataClientDependentAuthenticatorTest {

    static final AtomicInteger CREATED = new AtomicInteger();
    static final AtomicInteger DESTROYED = new AtomicInteger();

    private static final String SEEN_AUTHORIZATION = "X-Seen-Authorization";

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar.addClasses(DependentAuthenticator.class))
            .overrideRuntimeConfigKey("quarkus.odata-client.service-root", startStub() + "/odata");

    @Inject
    ODataClient client;

    @Test
    void validationInstanceIsDestroyedAndTheClientStillAuthenticates() {
        // Nothing has used the (lazy) client yet: the one instance so far came from the validation
        assertEquals(1, CREATED.get(), "the validation looked the authenticator up once");
        assertEquals(1, DESTROYED.get(), "the @Dependent instance made for validation is destroyed");

        String serviceRoot = ConfigProvider.getConfig().getValue("quarkus.odata-client.service-root", String.class);
        ODataRetrieveResponse<ClientServiceDocument> response =
                client.getRetrieveRequestFactory().getServiceDocumentRequest(serviceRoot).execute();

        assertEquals(200, response.getStatusCode());
        assertEquals(List.of("Bearer tok"), List.copyOf(response.getHeader(SEEN_AUTHORIZATION)));
    }

    /**
     * A {@code @Dependent} authenticator counting its instances and their destruction.
     */
    @Dependent
    public static class DependentAuthenticator implements ODataClientAuthenticator {

        public DependentAuthenticator() {
            CREATED.incrementAndGet();
        }

        @PreDestroy
        void destroyed() {
            DESTROYED.incrementAndGet();
        }

        @Override
        public Optional<String> bearerToken(String clientName) {
            return Optional.of("tok");
        }
    }

    /**
     * Starts a stub OData service on a free port that echoes the Authorization header. Daemon
     * threads; QuarkusUnitTest loads this class twice, the application uses the first stub.
     */
    private static String startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread thread = new Thread(r, "odata-stub");
                thread.setDaemon(true);
                return thread;
            }));
            server.createContext("/", ODataClientDependentAuthenticatorTest::serviceDocument);
            server.start();
            return "http://127.0.0.1:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void serviceDocument(HttpExchange exchange) throws IOException {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        exchange.getResponseHeaders().add(SEEN_AUTHORIZATION, authorization == null ? "<none>" : authorization);
        byte[] body = "{\"@odata.context\":\"$metadata\",\"value\":[]}".getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json;odata.metadata=minimal");
        exchange.getResponseHeaders().add("OData-Version", "4.0");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
