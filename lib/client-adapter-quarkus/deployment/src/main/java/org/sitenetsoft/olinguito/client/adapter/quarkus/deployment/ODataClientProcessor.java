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
 * Copyright 2026 SiteNetSoft - Client validation runs after run-time-init synthetic beans
 */
package org.sitenetsoft.olinguito.client.adapter.quarkus.deployment;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Default;

import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.SyntheticBeansRuntimeInitBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.Consume;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ReflectiveClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;
import io.smallrye.common.annotation.Identifier;
import io.smallrye.config.NameIterator;

import org.eclipse.microprofile.config.ConfigProvider;

import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientAuthenticator;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientNames;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientRecorder;
import org.sitenetsoft.olinguito.client.adapter.quarkus.runtime.ODataClientsBuildTimeConfig;
import org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient;
import org.sitenetsoft.olinguito.client.api.ODataClient;
import org.sitenetsoft.olinguito.client.api.http.HttpClientFactory;

/**
 * Quarkus deployment processor for the OData client extension.
 * Creates synthetic CDI beans for each configured OData client.
 */
public class ODataClientProcessor {

    private static final String FEATURE = "olinguito-odata-client";

    private static final String PREFIX = "quarkus.odata-client.";

    /**
     * Configuration groups of the default client; a first segment with any other name followed
     * by more segments names a client, as in {@code quarkus.odata-client.billing.service-root}.
     */
    private static final Set<String> DEFAULT_CLIENT_GROUPS = Set.of("basic-auth", "proxy");

    /**
     * Registers the OData client feature.
     */
    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    /**
     * Creates the OData client build item with configuration for all named clients.
     * A named client is declared by any {@code quarkus.odata-client.<name>.*} property present
     * at build time, including run-time ones such as {@code service-root}.
     */
    @BuildStep
    ODataClientBuildItem createBuildItem(ODataClientsBuildTimeConfig config) {
        Map<String, ODataClientBuildItem.ClientEntry> clients = new LinkedHashMap<>();
        for (var entry : config.clients().entrySet()) {
            if (DEFAULT_CLIENT_GROUPS.contains(entry.getKey())) {
                // quarkus.odata-client.basic-auth.enabled is the default client's group, not a client
                continue;
            }
            clients.put(entry.getKey(), new ODataClientBuildItem.ClientEntry(entry.getValue().enabled()));
        }
        for (String name : clientNames(ConfigProvider.getConfig().getPropertyNames())) {
            clients.putIfAbsent(name, new ODataClientBuildItem.ClientEntry(true));
        }
        // Ensure the default client always exists
        clients.putIfAbsent(ODataClientNames.DEFAULT, new ODataClientBuildItem.ClientEntry(true));
        return new ODataClientBuildItem(clients);
    }

    /**
     * Returns the names of the named clients that the given property names configure.
     */
    static Set<String> clientNames(Iterable<String> propertyNames) {
        Set<String> names = new LinkedHashSet<>();
        for (String propertyName : propertyNames) {
            if (!propertyName.startsWith(PREFIX)) {
                continue;
            }
            NameIterator segments = new NameIterator(propertyName.substring(PREFIX.length()));
            if (!segments.hasNext()) {
                continue;
            }
            String first = segments.getNextSegment();
            segments.next();
            if (segments.hasNext() && !DEFAULT_CLIENT_GROUPS.contains(first)) {
                names.add(first);
            }
        }
        return names;
    }

    /**
     * Marks user-provided HttpClientFactory and ODataClientAuthenticator beans as unremovable
     * so they are available for lookup from the recorder.
     */
    @BuildStep
    void markUserBeansUnremovable(BuildProducer<UnremovableBeanBuildItem> unremovable) {
        unremovable.produce(UnremovableBeanBuildItem.beanTypes(HttpClientFactory.class));
        unremovable.produce(UnremovableBeanBuildItem.beanTypes(ODataClientAuthenticator.class));
    }

    /**
     * Creates synthetic CDI beans for each configured OData client. The beans are created
     * lazily from the run-time configuration, and injecting the {@code EdmEnabledODataClient}
     * requires the client's run-time {@code service-root}; {@link #validateClients} checks the
     * HTTP set-up at start.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    void createClientBeans(
            ODataClientBuildItem buildItem,
            ODataClientRecorder recorder,
            BuildProducer<SyntheticBeanBuildItem> syntheticBeans) {

        for (var entry : buildItem.getClients().entrySet()) {
            String clientName = entry.getKey();
            if (!entry.getValue().enabled()) {
                continue;
            }

            boolean isDefault = ODataClientNames.isDefault(clientName);

            // ODataClient bean
            var clientConfigurator = SyntheticBeanBuildItem
                    .configure(ODataClient.class)
                    .scope(ApplicationScoped.class)
                    .setRuntimeInit()
                    .supplier(recorder.clientSupplier(clientName))
                    .unremovable();

            if (isDefault) {
                clientConfigurator.addQualifier().annotation(Default.class).done();
            }
            clientConfigurator.addQualifier().annotation(Identifier.class)
                    .addValue("value", clientName).done();

            syntheticBeans.produce(clientConfigurator.done());

            // EdmEnabledODataClient bean (the service root is read at run time)
            var edmConfigurator = SyntheticBeanBuildItem
                    .configure(EdmEnabledODataClient.class)
                    .scope(ApplicationScoped.class)
                    .setRuntimeInit()
                    .supplier(recorder.edmEnabledClientSupplier(clientName))
                    .unremovable();

            if (isDefault) {
                edmConfigurator.addQualifier().annotation(Default.class).done();
            }
            edmConfigurator.addQualifier().annotation(Identifier.class)
                    .addValue("value", clientName).done();

            syntheticBeans.produce(edmConfigurator.done());
        }
    }

    /**
     * Validates the HTTP set-up of every enabled client at start, so misconfiguration fails the
     * application instead of the first use of a lazily created client bean. It consumes
     * {@link SyntheticBeansRuntimeInitBuildItem}, so it runs once every extension's run-time-init
     * synthetic bean is ready: an {@code ODataClientAuthenticator} may inject, for example, an
     * OIDC client produced that way.
     */
    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    @Consume(SyntheticBeansRuntimeInitBuildItem.class)
    void validateClients(ODataClientBuildItem buildItem, ODataClientRecorder recorder) {
        for (var entry : buildItem.getClients().entrySet()) {
            if (entry.getValue().enabled()) {
                recorder.validateClient(entry.getKey());
            }
        }
    }

    /**
     * Registers classes for reflection (needed for native image).
     */
    @BuildStep
    void registerReflection(BuildProducer<ReflectiveClassBuildItem> reflectiveClasses) {
        // OData client API and core classes
        reflectiveClasses.produce(ReflectiveClassBuildItem.builder(
                // Client API
                "org.sitenetsoft.olinguito.client.api.ODataClient",
                "org.sitenetsoft.olinguito.client.api.EdmEnabledODataClient",
                "org.sitenetsoft.olinguito.client.api.Configuration",

                // Client core implementation
                "org.sitenetsoft.olinguito.client.core.ODataClientImpl",
                "org.sitenetsoft.olinguito.client.core.EdmEnabledODataClientImpl",
                "org.sitenetsoft.olinguito.client.core.ODataClientFactory",
                "org.sitenetsoft.olinguito.client.core.ConfigurationImpl",

                // HTTP factories (Apache adapter)
                "org.sitenetsoft.olinguito.client.core.http.DefaultHttpClientFactory",
                "org.sitenetsoft.olinguito.client.core.http.BasicAuthHttpClientFactory",
                "org.sitenetsoft.olinguito.client.core.http.ProxyWrappingHttpClientFactory",
                "org.sitenetsoft.olinguito.client.core.http.AbstractHttpClientFactory",
                "org.sitenetsoft.olinguito.client.core.http.DefaultHttpUriRequestFactory",

                // HTTP factories (OkHttp adapter — optional, may not be on classpath)
                "org.sitenetsoft.olinguito.client.adapter.okhttp.OkHttpClientFactory",
                "org.sitenetsoft.olinguito.client.adapter.okhttp.OkHttpUriRequestFactory",
                "org.sitenetsoft.olinguito.client.adapter.okhttp.OkHttpBasicAuthClientFactory",

                // Serialization
                "org.sitenetsoft.olinguito.client.core.serialization.JsonDeserializer",

                // Common API classes
                "org.sitenetsoft.olinguito.commons.api.edm.Edm",
                "org.sitenetsoft.olinguito.commons.api.format.ContentType"
        ).methods().fields().build());

        // Jackson classes for JSON serialization
        reflectiveClasses.produce(ReflectiveClassBuildItem.builder(
                "com.fasterxml.jackson.core.JsonGenerator",
                "com.fasterxml.jackson.core.JsonParser",
                "com.fasterxml.jackson.databind.ObjectMapper"
        ).methods().build());
    }

    /**
     * Registers classes that need runtime initialization (for native image).
     */
    @BuildStep
    void registerRuntimeInit(BuildProducer<RuntimeInitializedClassBuildItem> runtimeInit) {
        // AbstractHttpClientFactory has a static block that loads client.properties
        runtimeInit.produce(new RuntimeInitializedClassBuildItem(
                "org.sitenetsoft.olinguito.client.core.http.AbstractHttpClientFactory"));

        // XML parser classes that need runtime initialization
        runtimeInit.produce(new RuntimeInitializedClassBuildItem(
                "com.fasterxml.aalto.async.AsyncByteScanner"));
        runtimeInit.produce(new RuntimeInitializedClassBuildItem(
                "com.fasterxml.aalto.in.ByteSourceBootstrapper"));
    }

    /**
     * Registers native image resources.
     */
    @BuildStep
    void registerResources(BuildProducer<NativeImageResourceBuildItem> resources) {
        // client.properties is loaded by AbstractHttpClientFactory's static initializer
        resources.produce(new NativeImageResourceBuildItem(
                "org/sitenetsoft/olinguito/client/core/http/client.properties"));
    }
}
