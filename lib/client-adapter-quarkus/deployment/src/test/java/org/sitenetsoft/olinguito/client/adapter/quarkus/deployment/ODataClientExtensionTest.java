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

import java.util.Optional;

import jakarta.inject.Inject;

import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusUnitTest;
import io.smallrye.common.annotation.Identifier;

import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.http.WrappingHttpClientFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for the OData client Quarkus extension: the application builds and boots
 * with one configured default client and one named client.
 */
class ODataClientExtensionTest {

    @RegisterExtension
    static final QuarkusUnitTest unitTest = new QuarkusUnitTest()
            .withApplicationRoot(jar -> jar
                    .addAsResource("application.properties"));

    @Inject
    ODataClient client;

    @Inject
    EdmEnabledODataClient edmClient;

    @Inject
    @Identifier("billing")
    ODataClient billingClient;

    @Inject
    @Identifier("billing")
    EdmEnabledODataClient billingEdmClient;

    @Test
    void testExtensionLoads() {
        assertNotNull(client, "the default ODataClient is injectable");
        assertNotNull(client.getConfiguration(), "the default ODataClient is configured");
    }

    @Test
    void serviceRootComesFromConfiguration() {
        assertEquals("https://test.example.com", edmClient.getServiceRoot());
    }

    @Test
    void namedClientDeclaredByRunTimePropertiesOnly() {
        assertNotNull(billingClient, "the named ODataClient is injectable");
        assertNotSame(client, billingClient, "the named client is its own instance");
        assertEquals("https://billing.example.com", billingEdmClient.getServiceRoot());
    }

    @Test
    void runTimeGroupsOfTheDefaultClientAreNotClients() {
        for (String group : new String[] {"basic-auth", "proxy"}) {
            assertTrue(Arc.container().select(ODataClient.class, Identifier.Literal.of(group)).isUnsatisfied(),
                    group + " is a configuration group of the default client, not a client name");
        }
    }

    @Test
    void basicAuthAndProxyAreOffByDefault() {
        // The build-time enabled flag must not leak into the run-time groups' enabled flags
        assertEquals(Optional.of(Boolean.FALSE), ConfigProvider.getConfig()
                .getOptionalValue("quarkus.odata-client.basic-auth.enabled", Boolean.class));
        assertEquals(Optional.of(Boolean.FALSE), ConfigProvider.getConfig()
                .getOptionalValue("quarkus.odata-client.proxy.enabled", Boolean.class));
    }

    @Test
    void noAuthenticatorBeanMeansNoBearerDecorator() {
        assertFalse(client.getConfiguration().getHttpClientFactory() instanceof WrappingHttpClientFactory,
                "without an ODataClientAuthenticator bean the adapter factory is used as is");
    }
}
