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
 * Copyright 2026 SiteNetSoft - Named/multi-client support for Quarkus OData client extension
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): bearer origin binding tests
 * Copyright 2026 SiteNetSoft - Final review: per-client authenticator test
 */
package org.sitenetsoft.olinguito.client.adapter.quarkus.runtime;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.quarkus.runtime.RuntimeValue;

import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.http.HttpClientFactory;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpRequest;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpResponse;
import org.sitenetsoft.olinguito.client.api.http.WrappingHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.http.BasicAuthHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.http.DefaultHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.http.ProxyWrappingHttpClientFactory;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ODataClientRecorder}.
 * Note: the Arc container is not available in unit tests, so bean lookups find nothing and the
 * composition is exercised through its static entry points.
 */
class ODataClientRecorderTest {

    private static final URI SERVICE = URI.create("http://localhost:1/odata");

    private static ODataClientRecorder recorder(
            Map<String, ODataClientsRuntimeConfig.ODataClientRuntimeConfig> clients) {
        ODataClientsRuntimeConfig runtimeConfig = mock(ODataClientsRuntimeConfig.class);
        when(runtimeConfig.clients()).thenReturn(clients);
        return new ODataClientRecorder(new RuntimeValue<>(runtimeConfig));
    }

    private static ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig(
            Optional<String> serviceRoot, boolean basicAuth, Optional<String> proxyUri) {
        ODataClientsRuntimeConfig.ODataClientRuntimeConfig config =
                mock(ODataClientsRuntimeConfig.ODataClientRuntimeConfig.class);
        when(config.serviceRoot()).thenReturn(serviceRoot);
        when(config.httpAdapter()).thenReturn("apache");
        when(config.defaultPubFormat()).thenReturn("JSON");

        ODataClientsRuntimeConfig.BasicAuthConfig basic = mock(ODataClientsRuntimeConfig.BasicAuthConfig.class);
        when(basic.enabled()).thenReturn(basicAuth);
        when(basic.username()).thenReturn(Optional.of("user"));
        when(basic.password()).thenReturn(Optional.of("secret"));
        when(config.basicAuth()).thenReturn(basic);

        ODataClientsRuntimeConfig.ProxyConfig proxy = mock(ODataClientsRuntimeConfig.ProxyConfig.class);
        when(proxy.enabled()).thenReturn(proxyUri.isPresent());
        when(proxy.uri()).thenReturn(proxyUri);
        when(proxy.username()).thenReturn(Optional.empty());
        when(proxy.password()).thenReturn(Optional.empty());
        when(config.proxy()).thenReturn(proxy);
        return config;
    }

    @Test
    void testCreateClientReturnsNonNull() {
        ODataClient client = recorder(Map.of()).clientSupplier("<default>").get();
        assertNotNull(client, "ODataClient should not be null");
    }

    @Test
    void testCreateClientWithMissingConfigEntry() {
        // A client name not in the config map should not throw
        assertDoesNotThrow(() -> recorder(Map.of()).clientSupplier("nonexistent").get());
    }

    @Test
    void testCreateClientWithEmptyConfigMap() {
        ODataClient client = recorder(Map.of()).clientSupplier("<default>").get();
        assertInstanceOf(DefaultHttpClientFactory.class, client.getConfiguration().getHttpClientFactory(),
                "ODataClient should be created with the adapter default even with empty config");
    }

    @Test
    void edmEnabledClientUsesTheRuntimeServiceRoot() {
        EdmEnabledODataClient client = recorder(Map.of("billing",
                clientConfig(Optional.of("https://billing.example.com"), false, Optional.empty())))
                .edmEnabledClientSupplier("billing").get();
        assertEquals("https://billing.example.com", client.getServiceRoot());
    }

    @Test
    void edmEnabledClientWithoutServiceRootFailsWithThePropertyName() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> recorder(Map.of()).edmEnabledClientSupplier("<default>").get());
        assertTrue(e.getMessage().contains("quarkus.odata-client.service-root"), e.getMessage());

        IllegalStateException named = assertThrows(IllegalStateException.class,
                () -> recorder(Map.of()).edmEnabledClientSupplier("billing").get());
        assertTrue(named.getMessage().contains("quarkus.odata-client.billing.service-root"), named.getMessage());
    }

    @Test
    void userFactoryIsKeptWhenNothingElseIsConfigured() {
        HttpClientFactory user = new DefaultHttpClientFactory();
        assertSame(user, ODataClientRecorder.composeHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), user,
                clientConfig(Optional.empty(), false, Optional.empty())));
        assertSame(user, ODataClientRecorder.composeHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), user, null));
    }

    @Test
    void basicAuthWithAUserFactoryFailsInsteadOfBeingDropped() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> ODataClientRecorder.composeHttpClientFactory(
                        "<default>", new DefaultHttpClientFactory(), new DefaultHttpClientFactory(),
                        clientConfig(Optional.empty(), true, Optional.empty())));
        assertTrue(e.getMessage().contains("quarkus.odata-client.basic-auth.enabled"), e.getMessage());
    }

    @Test
    void basicAuthWithoutUserFactoryUsesTheBasicAuthFactory() {
        assertInstanceOf(BasicAuthHttpClientFactory.class, ODataClientRecorder.composeHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), null,
                clientConfig(Optional.empty(), true, Optional.empty())));
    }

    @Test
    void proxyWrapsTheUserFactory() {
        HttpClientFactory user = new DefaultHttpClientFactory();
        HttpClientFactory composed = ODataClientRecorder.composeHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), user,
                clientConfig(Optional.empty(), false, Optional.of("http://proxy.example.com:3128")));
        ProxyWrappingHttpClientFactory proxy = assertInstanceOf(ProxyWrappingHttpClientFactory.class, composed);
        assertSame(user, proxy.getWrappedHttpClientFactory());
    }

    @Test
    void proxyWithoutBasicAuthIsApplied() {
        HttpClientFactory adapterDefault = new DefaultHttpClientFactory();
        HttpClientFactory composed = ODataClientRecorder.composeHttpClientFactory(
                "<default>", adapterDefault, null,
                clientConfig(Optional.empty(), false, Optional.of("http://proxy.example.com:3128")));
        ProxyWrappingHttpClientFactory proxy = assertInstanceOf(ProxyWrappingHttpClientFactory.class, composed);
        assertSame(adapterDefault, proxy.getWrappedHttpClientFactory());
    }

    @Test
    void proxyWrapsTheBasicAuthFactory() {
        HttpClientFactory composed = ODataClientRecorder.composeHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), null,
                clientConfig(Optional.empty(), true, Optional.of("http://proxy.example.com:3128")));
        ProxyWrappingHttpClientFactory proxy = assertInstanceOf(ProxyWrappingHttpClientFactory.class, composed);
        assertInstanceOf(BasicAuthHttpClientFactory.class, proxy.getWrappedHttpClientFactory());
    }

    @Test
    void proxyOverANonApacheFactoryFailsInsteadOfBeingDropped() {
        HttpClientFactory user = new RecordingFactory();
        assertThrows(IllegalStateException.class, () -> ODataClientRecorder.composeHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), user,
                clientConfig(Optional.empty(), false, Optional.of("http://proxy.example.com:3128"))));
    }

    @Test
    void noAuthenticatorLeavesTheFactoryUnchanged() {
        HttpClientFactory factory = new RecordingFactory();
        assertSame(factory, ODataClientRecorder.withAuthenticator(factory, "<default>", null));
    }

    @Test
    void authenticatorTokenIsAddedOnEveryRequestAndTheDelegateIsKept() {
        RecordingFactory user = new RecordingFactory();
        List<String> tokens = new ArrayList<>(List.of("tok-1", "tok-2"));
        List<String> askedFor = new ArrayList<>();
        HttpClientFactory factory = ODataClientRecorder.withAuthenticator(user, "billing", name -> {
            askedFor.add(name);
            return Optional.of(tokens.remove(0));
        });
        assertSame(user, assertInstanceOf(WrappingHttpClientFactory.class, factory).getWrappedHttpClientFactory());

        ODataHttpClient client = factory.create(HttpMethod.GET, SERVICE);
        FakeRequest first = new FakeRequest();
        FakeRequest second = new FakeRequest();
        client.execute(first);
        client.execute(second);

        assertEquals("Bearer tok-1", first.headers.get("Authorization"));
        assertEquals("Bearer tok-2", second.headers.get("Authorization"), "the token is not cached");
        assertEquals(List.of("billing", "billing"), askedFor);
        assertEquals(List.of(first, second), user.client.executed, "the user factory's client sends the requests");

        factory.close(client);
        assertTrue(user.closed.contains(user.client), "close reaches the delegate's own client");
    }

    @Test
    void emptyTokenSendsNoAuthorizationHeader() {
        RecordingFactory user = new RecordingFactory();
        HttpClientFactory factory = ODataClientRecorder.withAuthenticator(user, "<default>", name -> Optional.empty());
        FakeRequest request = new FakeRequest();
        factory.create(HttpMethod.GET, SERVICE).execute(request);
        assertTrue(request.headers.isEmpty(), "no token, no header");
    }

    @Test
    void explicitAuthorizationHeaderOnTheRequestWins() {
        HttpClientFactory factory = ODataClientRecorder.withAuthenticator(
                new RecordingFactory(), "<default>", name -> Optional.of("tok-123"));
        FakeRequest request = new FakeRequest();
        request.addHeader("authorization", "Basic abc");
        factory.create(HttpMethod.GET, SERVICE).execute(request);
        assertEquals(Map.of("authorization", "Basic abc"), request.headers);
    }

    @Test
    void bearerAuthenticatorAndBasicAuthAreExclusive() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> ODataClientRecorder.buildHttpClientFactory(
                        "billing", new DefaultHttpClientFactory(), null, name -> Optional.of("tok"),
                        clientConfig(Optional.empty(), true, Optional.empty())));
        assertTrue(e.getMessage().contains("'billing'"), e.getMessage());
        assertTrue(e.getMessage().contains("quarkus.odata-client.billing.basic-auth.enabled"), e.getMessage());
        assertTrue(e.getMessage().contains("ODataClientAuthenticator"), e.getMessage());
    }

    @Test
    void authenticatorThatDoesNotApplyLeavesABasicAuthClientAlone() {
        ODataClientAuthenticator billingOnly = new ODataClientAuthenticator() {
            @Override
            public Optional<String> bearerToken(String clientName) {
                return Optional.of("tok");
            }

            @Override
            public boolean appliesTo(String clientName) {
                return "billing".equals(clientName);
            }
        };
        HttpClientFactory erp = assertDoesNotThrow(() -> ODataClientRecorder.buildHttpClientFactory(
                "erp", new DefaultHttpClientFactory(), null, billingOnly,
                clientConfig(Optional.empty(), true, Optional.empty())));
        assertInstanceOf(BasicAuthHttpClientFactory.class, erp, "no bearer decorator on a client it does not apply to");

        assertThrows(IllegalStateException.class, () -> ODataClientRecorder.buildHttpClientFactory(
                "billing", new DefaultHttpClientFactory(), null, billingOnly,
                clientConfig(Optional.empty(), true, Optional.empty())),
                "an authenticator that applies to a basic-auth client still fails");
        HttpClientFactory billing = ODataClientRecorder.buildHttpClientFactory(
                "billing", new DefaultHttpClientFactory(), new RecordingFactory(), billingOnly,
                clientConfig(Optional.empty(), false, Optional.empty()));
        assertEquals("Bearer tok", authorizationSentTo(billing, "https://billing.example.com/odata"));
    }

    @Test
    void bearerAuthenticatorWithoutBasicAuthWrapsTheComposedFactory() {
        HttpClientFactory user = new DefaultHttpClientFactory();
        HttpClientFactory factory = ODataClientRecorder.buildHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), user, name -> Optional.of("tok"),
                clientConfig(Optional.empty(), false, Optional.empty()));
        assertSame(user, assertInstanceOf(WrappingHttpClientFactory.class, factory).getWrappedHttpClientFactory());
    }

    @Test
    void validateClientPassesForAPlainConfiguration() {
        assertDoesNotThrow(() -> recorder(Map.of("billing",
                clientConfig(Optional.empty(), true, Optional.of("http://proxy.example.com:3128"))))
                .validateClient("billing"));
    }

    @Test
    void bearerTokenGoesOnlyToTheServiceRootOrigin() {
        HttpClientFactory factory = ODataClientRecorder.withAuthenticator(
                new RecordingFactory(), "<default>", name -> Optional.of("tok-123"),
                URI.create("https://svc.example.com/odata"));

        assertEquals("Bearer tok-123", authorizationSentTo(factory, "https://svc.example.com/odata/People"));
        assertEquals("Bearer tok-123", authorizationSentTo(factory, "https://SVC.example.com:443/odata/$batch"));
        assertEquals(null, authorizationSentTo(factory, "https://other.example.net/odata/People"));
        assertEquals(null, authorizationSentTo(factory, "https://svc.example.com.other.test/odata"));
        assertEquals(null, authorizationSentTo(factory, "http://svc.example.com/odata/People"), "scheme");
        assertEquals(null, authorizationSentTo(factory, "https://svc.example.com:8443/odata"), "port");
    }

    @Test
    void configuredServiceRootBindsTheBearerToken() {
        HttpClientFactory factory = ODataClientRecorder.buildHttpClientFactory(
                "billing", new DefaultHttpClientFactory(), new RecordingFactory(), name -> Optional.of("tok"),
                clientConfig(Optional.of("https://billing.example.com/odata"), false, Optional.empty()));

        assertEquals("Bearer tok", authorizationSentTo(factory, "https://billing.example.com/odata/Invoices"));
        assertEquals(null, authorizationSentTo(factory, "https://elsewhere.example.com/odata/Invoices"));
    }

    @Test
    void withoutServiceRootTheBearerTokenGoesToEveryRequest() {
        HttpClientFactory factory = ODataClientRecorder.buildHttpClientFactory(
                "<default>", new DefaultHttpClientFactory(), new RecordingFactory(), name -> Optional.of("tok"),
                clientConfig(Optional.empty(), false, Optional.empty()));

        assertEquals("Bearer tok", authorizationSentTo(factory, "https://any.example.com/odata"));
    }

    @Test
    void relativeServiceRootFailsWithThePropertyName() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> ODataClientRecorder.buildHttpClientFactory(
                        "billing", new DefaultHttpClientFactory(), null, name -> Optional.of("tok"),
                        clientConfig(Optional.of("/odata"), false, Optional.empty())));
        assertTrue(e.getMessage().contains("quarkus.odata-client.billing.service-root"), e.getMessage());
    }

    @Test
    void callerSetAuthorizationIsStillSentToAnotherOrigin() {
        HttpClientFactory factory = ODataClientRecorder.withAuthenticator(
                new RecordingFactory(), "<default>", name -> Optional.of("tok-123"),
                URI.create("https://svc.example.com/odata"));
        FakeRequest request = new FakeRequest(URI.create("https://media.example.net/blob/1"));
        request.addHeader("Authorization", "Bearer caller-chosen");

        factory.create(HttpMethod.GET, request.getURI()).execute(request);

        assertEquals(Map.of("Authorization", "Bearer caller-chosen"), request.headers,
                "the caller's header is the escape hatch for cross-origin links");
    }

    @Test
    void serviceRootTheJdkCannotParseBootsWithoutAnAuthenticator() {
        ODataClientsRuntimeConfig.ODataClientRuntimeConfig config =
                clientConfig(Optional.of("http://odata_service:8080/odata"), false, Optional.empty());
        assertDoesNotThrow(() -> ODataClientRecorder.buildHttpClientFactory(
                "billing", new DefaultHttpClientFactory(), null, null, config));
        assertDoesNotThrow(() -> recorder(Map.of("billing", config)).validateClient("billing"));
    }

    @Test
    void serviceRootTheJdkCannotParseFailsWithAnAuthenticator() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> ODataClientRecorder.buildHttpClientFactory(
                        "billing", new DefaultHttpClientFactory(), null, name -> Optional.of("tok"),
                        clientConfig(Optional.of("http://odata_service:8080/odata"), false, Optional.empty())));
        assertTrue(e.getMessage().contains("quarkus.odata-client.billing.service-root"), e.getMessage());
        assertTrue(e.getMessage().contains("http(s) URI with a host the JDK can parse"), e.getMessage());
    }

    @Test
    void nonHttpServiceRootFailsWithAnAuthenticator() {
        assertThrows(IllegalStateException.class, () -> ODataClientRecorder.buildHttpClientFactory(
                "billing", new DefaultHttpClientFactory(), null, name -> Optional.of("tok"),
                clientConfig(Optional.of("ftp://files.example.com/odata"), false, Optional.empty())));
    }

    private static String authorizationSentTo(HttpClientFactory factory, String uri) {
        FakeRequest request = new FakeRequest(URI.create(uri));
        factory.create(HttpMethod.GET, request.getURI()).execute(request);
        return request.headers.get("Authorization");
    }

    /** A factory recording the client it creates and the clients it is asked to close. */
    private static final class RecordingFactory implements HttpClientFactory {
        final RecordingClient client = new RecordingClient();
        final List<ODataHttpClient> closed = new ArrayList<>();

        @Override
        public ODataHttpClient create(HttpMethod method, URI uri) {
            return client;
        }

        @Override
        public void close(ODataHttpClient httpClient) {
            closed.add(httpClient);
        }
    }

    /** A client recording the requests it executes. */
    private static final class RecordingClient implements ODataHttpClient {
        final List<ODataHttpRequest> executed = new ArrayList<>();

        @Override
        public ODataHttpResponse execute(ODataHttpRequest request) {
            executed.add(request);
            return null;
        }

        @Override
        public void close() {
            // nothing to release
        }
    }

    /** A request keeping its headers in a map. */
    private static final class FakeRequest implements ODataHttpRequest {
        final Map<String, String> headers = new LinkedHashMap<>();
        private final URI uri;

        FakeRequest() {
            this(SERVICE);
        }

        FakeRequest(URI uri) {
            this.uri = uri;
        }

        @Override
        public URI getURI() {
            return uri;
        }

        @Override
        public void addHeader(String name, String value) {
            headers.put(name, value);
        }

        @Override
        public Map<String, String> getAllHeaders() {
            return headers;
        }
    }
}
