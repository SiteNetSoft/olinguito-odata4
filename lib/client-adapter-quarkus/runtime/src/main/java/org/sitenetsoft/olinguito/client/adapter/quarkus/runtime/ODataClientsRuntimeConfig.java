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
 */
package org.sitenetsoft.olinguito.client.adapter.quarkus.runtime;

import java.util.Map;
import java.util.Optional;

import io.quarkus.runtime.annotations.ConfigDocMapKey;
import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithParentName;
import io.smallrye.config.WithUnnamedKey;

/**
 * Runtime configuration for the OData client extension.
 * Supports multiple named clients via map-based configuration.
 * <p>
 * Which clients exist is decided at build time: a named client is discovered from the
 * {@code quarkus.odata-client.<name>.*} property names present at build time in dotted form
 * (for example in {@code application.properties}). A client defined only through environment
 * variables or only in a profile not active at build time gets no bean.
 */
@ConfigMapping(prefix = "quarkus.odata-client")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface ODataClientsRuntimeConfig {

    /**
     * Named OData clients. The default (unnamed) client uses the {@code <default>} key.
     */
    @WithParentName
    @WithUnnamedKey("<default>")
    @ConfigDocMapKey("client-name")
    Map<String, ODataClientRuntimeConfig> clients();

    /**
     * Runtime configuration for a single OData client.
     */
    interface ODataClientRuntimeConfig {

        /**
         * The OData service root URL, read at run time. It is required to inject an
         * {@code EdmEnabledODataClient} for this client; the plain {@code ODataClient}
         * does not need it.
         */
        Optional<String> serviceRoot();

        /**
         * HTTP adapter to use. Supported values: {@code apache} (default, uses
         * Apache HttpComponents) and {@code okhttp} (uses OkHttp, requires
         * {@code odata-client-adapter-okhttp} on the classpath).
         */
        @WithDefault("apache")
        String httpAdapter();

        /**
         * Default publication format. Supported values: JSON, JSON_NO_METADATA,
         * JSON_FULL_METADATA, APPLICATION_XML, APPLICATION_ATOM_XML.
         */
        @WithDefault("JSON")
        String defaultPubFormat();

        /**
         * Whether to enable GZIP compression for requests.
         */
        @WithDefault("false")
        boolean gzipCompression();

        /**
         * Whether to use chunked transfer encoding.
         */
        @WithDefault("true")
        boolean chunked();

        /**
         * Whether to use key-as-segment URL convention.
         */
        @WithDefault("false")
        boolean keyAsSegment();

        /**
         * Whether to use fully qualified names for operations in URLs.
         */
        @WithDefault("true")
        boolean useUrlOperationFqn();

        /**
         * Whether to use X-HTTP-Method header for tunneling.
         */
        @WithDefault("false")
        boolean useXHttpMethod();

        /**
         * Whether to continue on error in batch requests.
         */
        @WithDefault("false")
        boolean continueOnError();

        /**
         * Whether to address derived types in URLs.
         */
        @WithDefault("true")
        boolean addressingDerivedTypes();

        /**
         * Basic authentication configuration.
         */
        BasicAuthConfig basicAuth();

        /**
         * HTTP proxy configuration.
         */
        ProxyConfig proxy();
    }

    /**
     * Basic authentication configuration group. Not combinable with a user-supplied
     * {@code HttpClientFactory} bean, which builds the HTTP client itself, nor with an
     * {@link ODataClientAuthenticator} bean: both set {@code Authorization}, so the
     * application fails at start when both apply to a client.
     */
    interface BasicAuthConfig {

        /**
         * Whether basic authentication is enabled.
         */
        @WithDefault("false")
        boolean enabled();

        /**
         * The username for basic authentication.
         */
        Optional<String> username();

        /**
         * The password for basic authentication.
         */
        Optional<String> password();
    }

    /**
     * HTTP proxy configuration group. Supported with the Apache adapter, including a
     * user-supplied {@code HttpClientFactory} bean that extends {@code DefaultHttpClientFactory}.
     */
    interface ProxyConfig {

        /**
         * Whether the HTTP proxy is enabled.
         */
        @WithDefault("false")
        boolean enabled();

        /**
         * The proxy URI (e.g., {@code http://proxy.example.com:8080}).
         */
        Optional<String> uri();

        /**
         * The proxy username for authentication.
         */
        Optional<String> username();

        /**
         * The proxy password for authentication.
         */
        Optional<String> password();
    }
}
