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
 * Copyright 2026 SiteNetSoft - Pluggable HTTP adapter support (apache/okhttp)
 * Copyright 2026 SiteNetSoft - Run-time configuration via RuntimeValue, bearer authenticator
 * Copyright 2026 SiteNetSoft - Bearer token bound to the service-root origin; validation releases its beans
 * Copyright 2026 SiteNetSoft - Final review: authenticator applied per client
 */
package org.sitenetsoft.olinguito.client.adapter.quarkus.runtime;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.arc.ClientProxy;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.runtime.RuntimeValue;
import io.quarkus.runtime.annotations.Recorder;

import jakarta.enterprise.inject.Default;

import org.jboss.logging.Logger;

import org.sitenetsoft.olinguito.client.api.Configuration;
import org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.http.HttpClientFactory;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpClient;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpRequest;
import org.sitenetsoft.olinguito.client.api.http.ODataHttpResponse;
import org.sitenetsoft.olinguito.client.api.http.WrappingHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.ODataClientFactory;
import org.sitenetsoft.olinguito.client.core.http.BasicAuthHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.http.DefaultHttpClientFactory;
import org.sitenetsoft.olinguito.client.core.http.ProxyWrappingHttpClientFactory;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;

/**
 * Quarkus recorder for the OData client extension.
 * <p>
 * The run-time configuration reaches the recorder through its constructor as a
 * {@link RuntimeValue}, so no build step consumes it. Clients are created lazily, when their
 * synthetic bean is first used, from the configuration and the CDI beans present at run time:
 * a user-supplied {@link HttpClientFactory} and an {@link ODataClientAuthenticator}.
 */
@Recorder
public class ODataClientRecorder {

    private static final Logger LOG = Logger.getLogger(ODataClientRecorder.class);

    static final String AUTHORIZATION = "Authorization";

    private static final String BASIC_AUTH_OKHTTP =
            "org.sitenetsoft.olinguito.client.adapter.okhttp.OkHttpBasicAuthClientFactory";

    private final RuntimeValue<ODataClientsRuntimeConfig> runtimeConfig;

    /**
     * Constructs the recorder with the run-time configuration injected by Quarkus.
     *
     * @param runtimeConfig run-time configuration for all clients
     */
    public ODataClientRecorder(RuntimeValue<ODataClientsRuntimeConfig> runtimeConfig) {
        this.runtimeConfig = runtimeConfig;
    }

    /**
     * Returns a supplier creating the {@link ODataClient} for the given client name.
     *
     * @param clientName the client name ({@code "<default>"} or a named key)
     * @return a supplier of the configured client
     */
    public Supplier<ODataClient> clientSupplier(String clientName) {
        return () -> createClient(clientName);
    }

    /**
     * Returns a supplier creating the {@link EdmEnabledODataClient} for the given client name.
     * The supplier fails when no {@code service-root} is configured for the client.
     *
     * @param clientName the client name ({@code "<default>"} or a named key)
     * @return a supplier of the configured EDM-enabled client
     */
    public Supplier<EdmEnabledODataClient> edmEnabledClientSupplier(String clientName) {
        return () -> createEdmEnabledClient(clientName);
    }

    ODataClient createClient(String clientName) {
        ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig = clientConfig(clientName);
        ODataClient client = adapterBuilder(clientConfig).build();
        configure(client.getConfiguration(), clientName, clientConfig);
        return client;
    }

    EdmEnabledODataClient createEdmEnabledClient(String clientName) {
        ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig = clientConfig(clientName);
        String serviceRoot = Optional.ofNullable(clientConfig)
                .flatMap(ODataClientsRuntimeConfig.ODataClientRuntimeConfig::serviceRoot)
                .filter(root -> !root.isBlank())
                .orElseThrow(() -> new IllegalStateException(
                        "No service root is configured for OData client '" + clientName
                        + "'; set " + propertyName(clientName, "service-root")
                        + " to inject an EdmEnabledODataClient"));
        EdmEnabledODataClient client = adapterBuilder(clientConfig).buildEdmEnabled(serviceRoot);
        configure(client.getConfiguration(), clientName, clientConfig);
        return client;
    }

    private ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig(String clientName) {
        Map<String, ODataClientsRuntimeConfig.ODataClientRuntimeConfig> clients =
                runtimeConfig.getValue().clients();
        return clients == null ? null : clients.get(clientName);
    }

    private static ODataClientFactory.Builder adapterBuilder(
            ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig) {
        ODataClientFactory.Builder builder = ODataClientFactory.builder();
        if (isOkHttp(clientConfig)) {
            builder.withOkHttp();
        } else {
            builder.withApache();
        }
        return builder;
    }

    private static void configure(
            Configuration config,
            String clientName,
            ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig) {

        config.setHttpClientFactory(buildHttpClientFactory(
                clientName,
                config.getHttpClientFactory(),
                lookupBean(HttpClientFactory.class),
                lookupBean(ODataClientAuthenticator.class),
                clientConfig));

        if (clientConfig == null) {
            return;
        }
        config.setDefaultPubFormat(resolveContentType(clientConfig.defaultPubFormat()));
        config.setGzipCompression(clientConfig.gzipCompression());
        config.setUseChuncked(clientConfig.chunked());
        config.setKeyAsSegment(clientConfig.keyAsSegment());
        config.setUseUrlOperationFQN(clientConfig.useUrlOperationFqn());
        config.setUseXHTTPMethod(clientConfig.useXHttpMethod());
        config.setContinueOnError(clientConfig.continueOnError());
        config.setAddressingDerivedTypes(clientConfig.addressingDerivedTypes());
    }

    /**
     * Validates the client's HTTP set-up at application start: resolves the user-supplied
     * {@link HttpClientFactory} and {@link ODataClientAuthenticator} beans and composes the
     * factory exactly as the client will, so misconfiguration fails at boot instead of on the
     * first use of the lazily created client bean. The composed factory is discarded.
     *
     * @param clientName the client name ({@code "<default>"} or a named key)
     */
    public void validateClient(String clientName) {
        ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig = clientConfig(clientName);
        // The handles destroy @Dependent instances created only for this check
        try (InstanceHandle<HttpClientFactory> userFactory = lookupHandle(HttpClientFactory.class);
                InstanceHandle<ODataClientAuthenticator> authenticator =
                        lookupHandle(ODataClientAuthenticator.class)) {
            buildHttpClientFactory(
                    clientName,
                    adapterBuilder(clientConfig).build().getConfiguration().getHttpClientFactory(),
                    userFactory == null ? null : userFactory.get(),
                    authenticator == null ? null : authenticator.get(),
                    clientConfig);
        }
    }

    /**
     * Builds the complete HTTP client factory of a client: {@link #composeHttpClientFactory}
     * then the bearer decorator. The authenticator is used only for the clients it
     * {@linkplain ODataClientAuthenticator#appliesTo(String) applies to}. For those, a bearer
     * authenticator and basic-auth are mutually exclusive, since both set the
     * {@code Authorization} header and one would silently win.
     *
     * @return the factory to install on the client
     */
    static HttpClientFactory buildHttpClientFactory(
            String clientName,
            HttpClientFactory adapterDefault,
            HttpClientFactory userFactory,
            ODataClientAuthenticator authenticatorBean,
            ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig) {

        ODataClientAuthenticator authenticator =
                authenticatorBean != null && authenticatorBean.appliesTo(clientName) ? authenticatorBean : null;
        if (authenticator != null && clientConfig != null && clientConfig.basicAuth().enabled()) {
            throw new IllegalStateException("OData client '" + clientName
                    + "': " + propertyName(clientName, "basic-auth.enabled")
                    + " is set, but an ODataClientAuthenticator bean supplies a bearer token; both set the"
                    + " Authorization header, so use one or the other");
        }
        return withAuthenticator(
                composeHttpClientFactory(clientName, adapterDefault, userFactory, clientConfig),
                clientName,
                authenticator,
                // The origin matters only to a bearer token; without one any service root may boot
                authenticator == null ? null : serviceRootOrigin(clientName, clientConfig));
    }

    /**
     * Returns the origin of the client's configured service root, or {@code null} when none is
     * configured.
     */
    private static URI serviceRootOrigin(
            String clientName, ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig) {
        Optional<String> serviceRoot = clientConfig == null || clientConfig.serviceRoot() == null
                ? Optional.empty()
                : clientConfig.serviceRoot().filter(root -> !root.isBlank());
        if (serviceRoot.isEmpty()) {
            return null;
        }
        String invalid = "OData client '" + clientName + "': an ODataClientAuthenticator bean binds the"
                + " bearer token to the service root's origin, so " + propertyName(clientName, "service-root")
                + " must be an absolute http(s) URI with a host the JDK can parse (java.net.URI)";
        URI root;
        try {
            root = URI.create(serviceRoot.get());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(invalid, e);
        }
        if (root.getHost() == null
                || !("http".equalsIgnoreCase(root.getScheme()) || "https".equalsIgnoreCase(root.getScheme()))) {
            throw new IllegalStateException(invalid);
        }
        return root;
    }

    /**
     * Builds the HTTP client factory of a client, composing instead of replacing:
     * the base is the user-supplied {@link HttpClientFactory} bean when present, else the
     * configured basic-auth factory, else the adapter default; a configured proxy then wraps
     * that base. Settings that cannot be honoured fail loudly instead of being dropped.
     *
     * @param clientName     the client name, for error messages
     * @param adapterDefault the factory the selected adapter installs by default
     * @param userFactory    the user-supplied factory bean, or {@code null}
     * @param clientConfig   the client's run-time configuration, or {@code null}
     * @return the factory to install on the client
     */
    static HttpClientFactory composeHttpClientFactory(
            String clientName,
            HttpClientFactory adapterDefault,
            HttpClientFactory userFactory,
            ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig) {

        HttpClientFactory base = userFactory != null ? userFactory : adapterDefault;
        if (clientConfig == null) {
            return base;
        }

        ODataClientsRuntimeConfig.BasicAuthConfig basicAuth = clientConfig.basicAuth();
        if (basicAuth.enabled() && basicAuth.username().isPresent() && basicAuth.password().isPresent()) {
            if (userFactory != null) {
                throw new IllegalStateException("OData client '" + clientName
                        + "': " + propertyName(clientName, "basic-auth.enabled")
                        + " is set, but an HttpClientFactory bean builds the HTTP client; set the"
                        + " credentials in that bean or disable basic-auth");
            }
            base = basicAuthFactory(clientConfig, basicAuth.username().get(), basicAuth.password().get());
        }

        ODataClientsRuntimeConfig.ProxyConfig proxy = clientConfig.proxy();
        if (proxy.enabled() && proxy.uri().isPresent()) {
            if (!(base instanceof DefaultHttpClientFactory apacheBase)) {
                throw new IllegalStateException("OData client '" + clientName
                        + "': " + propertyName(clientName, "proxy.enabled")
                        + " is set, but the proxy is supported only with the Apache adapter and an"
                        + " HttpClientFactory extending DefaultHttpClientFactory; found "
                        + ClientProxy.unwrap(base).getClass().getName());
            }
            URI proxyUri = URI.create(proxy.uri().get());
            base = proxy.username().isPresent() && proxy.password().isPresent()
                    ? new ProxyWrappingHttpClientFactory(
                            proxyUri, proxy.username().get(), proxy.password().get(), apacheBase)
                    : new ProxyWrappingHttpClientFactory(proxyUri, apacheBase);
        }
        return base;
    }

    /**
     * Wraps the factory so that every request carries {@code Authorization: Bearer <token>}
     * from the authenticator; returns the factory unchanged when there is no authenticator.
     *
     * @param factory       the factory to wrap, kept as the delegate
     * @param clientName    the client name passed to the authenticator
     * @param authenticator the authenticator bean, or {@code null}
     * @return the factory to install on the client
     */
    static HttpClientFactory withAuthenticator(
            HttpClientFactory factory, String clientName, ODataClientAuthenticator authenticator) {
        return withAuthenticator(factory, clientName, authenticator, null);
    }

    /**
     * Wraps the factory so that requests carry {@code Authorization: Bearer <token>} from the
     * authenticator. With a service root, only requests to the service root's origin (scheme,
     * host and port) carry the token, so a link or URI pointing at another host never receives it.
     *
     * @param factory       the factory to wrap, kept as the delegate
     * @param clientName    the client name passed to the authenticator
     * @param authenticator the authenticator bean, or {@code null}
     * @param serviceRoot   the configured service root, or {@code null} to send the token to every request
     * @return the factory to install on the client
     */
    static HttpClientFactory withAuthenticator(
            HttpClientFactory factory, String clientName, ODataClientAuthenticator authenticator,
            URI serviceRoot) {
        return authenticator == null
                ? factory
                : new BearerTokenHttpClientFactory(factory, clientName, authenticator, serviceRoot);
    }

    private static HttpClientFactory basicAuthFactory(
            ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig,
            String username,
            String password) {
        if (!isOkHttp(clientConfig)) {
            return new BasicAuthHttpClientFactory(username, password);
        }
        // The OkHttp adapter is an optional dependency, loaded only when selected
        try {
            return (HttpClientFactory) Class.forName(BASIC_AUTH_OKHTTP)
                    .getDeclaredConstructor(String.class, String.class)
                    .newInstance(username, password);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                    "Failed to create basic auth factory: " + BASIC_AUTH_OKHTTP, e);
        }
    }

    private static boolean isOkHttp(ODataClientsRuntimeConfig.ODataClientRuntimeConfig clientConfig) {
        return clientConfig != null && "okhttp".equalsIgnoreCase(clientConfig.httpAdapter());
    }

    private static <T> T lookupBean(Class<T> type) {
        InstanceHandle<T> handle = lookupHandle(type);
        return handle == null ? null : handle.get();
    }

    private static <T> InstanceHandle<T> lookupHandle(Class<T> type) {
        ArcContainer container = Arc.container();
        if (container == null) {
            return null;
        }
        var instance = container.select(type, Default.Literal.INSTANCE);
        if (instance.isAmbiguous()) {
            throw new IllegalStateException(
                    "More than one " + type.getName() + " bean is defined; the OData client extension needs one");
        }
        return instance.isResolvable() ? instance.getHandle() : null;
    }

    private static String propertyName(String clientName, String property) {
        return ODataClientNames.isDefault(clientName)
                ? "quarkus.odata-client." + property
                : "quarkus.odata-client." + clientName + "." + property;
    }

    static ContentType resolveContentType(String format) {
        return switch (format.toUpperCase(java.util.Locale.ROOT)) {
            case "JSON" -> ContentType.JSON;
            case "JSON_NO_METADATA" -> ContentType.JSON_NO_METADATA;
            case "JSON_FULL_METADATA" -> ContentType.JSON_FULL_METADATA;
            case "APPLICATION_XML" -> ContentType.APPLICATION_XML;
            case "APPLICATION_ATOM_XML" -> ContentType.APPLICATION_ATOM_XML;
            default -> ContentType.JSON;
        };
    }

    /**
     * Decorates an {@link HttpClientFactory}: the HTTP clients it creates add the bearer token
     * of the authenticator to every request. The token is asked for on each request.
     */
    static final class BearerTokenHttpClientFactory implements WrappingHttpClientFactory {

        private final HttpClientFactory delegate;
        private final String clientName;
        private final ODataClientAuthenticator authenticator;
        private final URI serviceRoot;

        BearerTokenHttpClientFactory(
                HttpClientFactory delegate, String clientName, ODataClientAuthenticator authenticator,
                URI serviceRoot) {
            this.delegate = delegate;
            this.clientName = clientName;
            this.authenticator = authenticator;
            this.serviceRoot = serviceRoot;
        }

        @Override
        public HttpClientFactory getWrappedHttpClientFactory() {
            return delegate;
        }

        @Override
        public ODataHttpClient create(HttpMethod method, URI uri) {
            return new BearerTokenHttpClient(delegate.create(method, uri), this);
        }

        @Override
        public void close(ODataHttpClient httpClient) {
            delegate.close(httpClient instanceof BearerTokenHttpClient bearer ? bearer.delegate : httpClient);
        }

        void authorize(ODataHttpRequest request) {
            if (hasAuthorization(request)) {
                // A header set explicitly on the request wins
                return;
            }
            if (serviceRoot != null && !sameOrigin(serviceRoot, request.getURI())) {
                // The token belongs to the service; another origin never receives it
                if (LOG.isDebugEnabled()) {
                    URI target = request.getURI();
                    LOG.debugf("OData client '%s': bearer token withheld from %s, not the service root's origin",
                            clientName, target == null ? "<no URI>" : target.getHost());
                }
                return;
            }
            authenticator.bearerToken(clientName)
                    .filter(token -> !token.isBlank())
                    .ifPresent(token -> request.addHeader(AUTHORIZATION, "Bearer " + token));
        }

        static boolean sameOrigin(URI expected, URI actual) {
            return actual != null
                    && expected.getScheme().equalsIgnoreCase(String.valueOf(actual.getScheme()))
                    && expected.getHost().equalsIgnoreCase(String.valueOf(actual.getHost()))
                    && effectivePort(expected) == effectivePort(actual);
        }

        private static int effectivePort(URI uri) {
            if (uri.getPort() != -1) {
                return uri.getPort();
            }
            return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
        }

        private static boolean hasAuthorization(ODataHttpRequest request) {
            Map<String, String> headers;
            try {
                headers = request.getAllHeaders();
            } catch (UnsupportedOperationException e) {
                return false;
            }
            return headers != null && headers.keySet().stream().anyMatch(AUTHORIZATION::equalsIgnoreCase);
        }
    }

    /**
     * An HTTP client adding the bearer token before delegating each request.
     */
    static final class BearerTokenHttpClient implements ODataHttpClient {

        private final ODataHttpClient delegate;
        private final BearerTokenHttpClientFactory factory;

        BearerTokenHttpClient(ODataHttpClient delegate, BearerTokenHttpClientFactory factory) {
            this.delegate = delegate;
            this.factory = factory;
        }

        @Override
        public ODataHttpResponse execute(ODataHttpRequest request) {
            factory.authorize(request);
            return delegate.execute(request);
        }

        @Override
        public CompletableFuture<ODataHttpResponse> executeAsync(ODataHttpRequest request) {
            factory.authorize(request);
            return delegate.executeAsync(request);
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
