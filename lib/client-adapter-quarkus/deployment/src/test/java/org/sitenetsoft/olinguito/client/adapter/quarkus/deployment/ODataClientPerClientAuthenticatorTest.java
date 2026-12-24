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
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.quarkus.test.QuarkusUnitTest;
import io.smallrye.common.annotation.Identifier;

import org.eclipse.microprofile.config.ConfigProvider;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientAuthenticator;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.communication.response.ODataRetrieveResponse;
import org.sitenetsoft.olinguito.client.api.domain.ClientServiceDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * One application, two named clients: {@code billing} authenticates with the bearer authenticator,
 * {@code erp} with basic-auth. The authenticator applies only to {@code billing}, so the application
 * starts, {@code billing} sends the bearer token and {@code erp} sends basic credentials and never
 * the bearer token.
 */
class ODataClientPerClientAuthenticatorTest {

    private static final String SEEN_AUTHORIZATION = "X-Seen-Authorization";

    private static HttpServer stub;

    private static final String STUB = startStub();

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar.addClasses(BillingOnlyAuthenticator.class))
            .overrideConfigKey("quarkus.odata-client.billing.service-root", STUB + "/billing")
            .overrideConfigKey("quarkus.odata-client.erp.service-root", STUB + "/erp")
            .overrideConfigKey("quarkus.odata-client.erp.basic-auth.enabled", "true")
            .overrideConfigKey("quarkus.odata-client.erp.basic-auth.username", "user")
            .overrideConfigKey("quarkus.odata-client.erp.basic-auth.password", "secret");

    @Inject
    @Identifier("billing")
    ODataClient billing;

    @Inject
    @Identifier("erp")
    ODataClient erp;

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    private static String serviceRoot(String client) {
        return ConfigProvider.getConfig()
                .getValue("quarkus.odata-client." + client + ".service-root", String.class);
    }

    @Test
    void bearerClientSendsTheToken() {
        ODataRetrieveResponse<ClientServiceDocument> response = billing.getRetrieveRequestFactory()
                .getServiceDocumentRequest(serviceRoot("billing")).execute();

        assertEquals(200, response.getStatusCode());
        assertEquals(List.of("Bearer billing-token"), List.copyOf(response.getHeader(SEEN_AUTHORIZATION)));
    }

    @Test
    void basicAuthClientSendsBasicCredentialsAndNoBearer() {
        ODataRetrieveResponse<ClientServiceDocument> response = erp.getRetrieveRequestFactory()
                .getServiceDocumentRequest(serviceRoot("erp")).execute();

        // The stub challenges a request without credentials and echoes the first one that has any:
        // a bearer token sent to erp would be echoed here instead of the basic credentials.
        String basic = "Basic " + Base64.getEncoder().encodeToString("user:secret".getBytes(StandardCharsets.UTF_8));
        assertEquals(200, response.getStatusCode());
        assertEquals(List.of(basic), List.copyOf(response.getHeader(SEEN_AUTHORIZATION)));
    }

    /**
     * Supplies a bearer token for {@code billing} only; {@code erp} uses basic-auth.
     */
    @ApplicationScoped
    public static class BillingOnlyAuthenticator implements ODataClientAuthenticator {

        @Override
        public boolean appliesTo(String clientName) {
            return "billing".equals(clientName);
        }

        @Override
        public Optional<String> bearerToken(String clientName) {
            return Optional.of(clientName + "-token");
        }
    }

    /**
     * Starts a stub OData service on a free port, on daemon threads. Under {@code /erp} it
     * answers a request without an {@code Authorization} header with a basic-auth challenge.
     * Every other request gets a service document echoing the {@code Authorization} it carried.
     * QuarkusUnitTest loads this class twice, which starts a second, identical stub; the
     * application is configured with the first one's address.
     */
    private static String startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread thread = new Thread(r, "odata-stub");
                thread.setDaemon(true);
                return thread;
            }));
            server.createContext("/", ODataClientPerClientAuthenticatorTest::handle);
            server.start();
            stub = server;
            return "http://127.0.0.1:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        Collection<String> authorization = exchange.getRequestHeaders().get("Authorization");
        if (exchange.getRequestURI().getPath().startsWith("/erp") && authorization == null) {
            exchange.getResponseHeaders().add("WWW-Authenticate", "Basic realm=\"erp\"");
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
            return;
        }
        exchange.getResponseHeaders().put(SEEN_AUTHORIZATION,
                authorization == null ? List.of("<none>") : List.copyOf(authorization));
        byte[] body = "{\"@odata.context\":\"$metadata\",\"value\":[]}".getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json;odata.metadata=minimal");
        exchange.getResponseHeaders().add("OData-Version", "4.0");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
