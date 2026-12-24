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
 * Copyright 2026 SiteNetSoft - Named/multi-service support for Quarkus OData server extension
 */
package org.sitenetsoft.olinguito.server.adapter.quarkus.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import io.quarkus.arc.Arc;
import io.quarkus.runtime.RuntimeValue;
import io.quarkus.runtime.annotations.Recorder;
import io.smallrye.common.annotation.Identifier;
import io.vertx.core.Handler;
import io.vertx.ext.web.Route;
import io.vertx.ext.web.RoutingContext;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logging.Logger;

import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEdmProvider;
import org.sitenetsoft.olinguito.commons.api.edmx.EdmxReference;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.ODataRequestHandler;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.api.processor.Processor;

/**
 * Quarkus recorder for OData server extension.
 * Creates per-service Vert.x route handlers with lazy, qualifier-aware CDI lookups.
 */
@Recorder
public class ODataRecorder {

    private static final Logger LOG = Logger.getLogger(ODataRecorder.class);

    private static final Map<String, ODataRequestHandler> HANDLERS = new ConcurrentHashMap<>();

    private final RuntimeValue<ODataServicesRuntimeConfig> runtimeConfig;

    /**
     * Constructs the recorder with runtime configuration injected by Quarkus.
     *
     * @param runtimeConfig runtime configuration for all services
     */
    public ODataRecorder(RuntimeValue<ODataServicesRuntimeConfig> runtimeConfig) {
        this.runtimeConfig = runtimeConfig;
    }

    /**
     * Creates a consumer that sets up an OData route on the Vert.x router.
     *
     * @param serviceName   the service name ({@code "<default>"} or a named key)
     * @param basePath      the OData base path
     * @return consumer to configure the route
     */
    public Consumer<Route> createRouteHandler(
            String serviceName,
            String basePath) {
        return route -> route.handler(createVertxHandler(serviceName, basePath));
    }

    /**
     * Creates a Vert.x route handler for the given OData service.
     *
     * @param serviceName   the service name ({@code "<default>"} or a named key)
     * @param basePath      the OData base path
     * @return handler for RoutingContext
     */
    public Handler<RoutingContext> createVertxHandler(
            String serviceName,
            String basePath) {
        // Read once, when the route is set up.
        var config = ConfigProvider.getConfig();
        String rootPath = config.getOptionalValue("quarkus.http.root-path", String.class).orElse("");
        boolean forwarding = config.getOptionalValue(
                "quarkus.http.proxy.proxy-address-forwarding", Boolean.class).orElse(false);
        boolean forwardedHost = config.getOptionalValue(
                "quarkus.http.proxy.enable-forwarded-host", Boolean.class).orElse(false);
        return ctx -> {
            try {
                ODataRequestHandler handler = getHandler(serviceName);
                if (handler != null) {
                    var serviceConfig = runtimeConfig.getValue().services().get(serviceName);
                    int split = serviceConfig != null ? serviceConfig.split() : 0;
                    boolean debug = serviceConfig != null && serviceConfig.debug();
                    new VertxODataHandler(handler, basePath, split, rootPath, forwarding, forwardedHost, debug)
                            .handle(ctx);
                } else {
                    ctx.response()
                            .setStatusCode(503)
                            .end("OData service not configured. "
                                    + "Please provide a CsdlEdmProvider bean"
                                    + (ODataServiceNames.isDefault(serviceName)
                                            ? "."
                                            : " qualified with @Identifier(\"" + serviceName + "\")."));
                }
            } catch (Exception e) {
                LOG.error("OData handler error", e);
                VertxODataHandler.sendError(ctx.response(), 500,
                        VertxODataHandler.CODE_SERVER_ERROR, VertxODataHandler.MSG_SERVER_ERROR);
            }
        };
    }

    /**
     * Creates a route customizer that reads request bodies before the OData handler runs, using the
     * body handler Quarkus itself installs, so {@code quarkus.http.limits.max-body-size} applies. The
     * OData routes are blocking, so the handler starts on a worker thread after the body has already
     * arrived; registering a body callback there would never fire.
     *
     * @param bodyHandler Quarkus's body handler
     * @return consumer adding the body handler to the route
     */
    public Consumer<Route> createBodyHandlerRoute(Handler<RoutingContext> bodyHandler) {
        return route -> route.handler(bodyHandler);
    }

    private static ODataRequestHandler getHandler(String serviceName) {
        return HANDLERS.computeIfAbsent(serviceName, ODataRecorder::initializeHandler);
    }

    private static ODataRequestHandler initializeHandler(String serviceName) {
        var container = Arc.container();
        if (container == null) {
            return null;
        }

        boolean isDefault = ODataServiceNames.isDefault(serviceName);

        // Look up CsdlEdmProvider — exactly one per service
        var edmProviderInstance = isDefault
                ? container.select(CsdlEdmProvider.class)
                : container.select(CsdlEdmProvider.class, Identifier.Literal.of(serviceName));
        if (!edmProviderInstance.isResolvable()) {
            return null;
        }

        OData odata = OData.newInstance();

        // Collect EdmxReference beans
        List<EdmxReference> references = new ArrayList<>();
        var refInstances = isDefault
                ? container.select(EdmxReference.class)
                : container.select(EdmxReference.class, Identifier.Literal.of(serviceName));
        if (!refInstances.isUnsatisfied()) {
            refInstances.forEach(references::add);
        }

        ServiceMetadata serviceMetadata = odata.createServiceMetadata(
                edmProviderInstance.get(),
                references.isEmpty() ? List.of() : references);

        ODataRequestHandler requestHandler = odata.createHandler(serviceMetadata);

        // Registered first so that a processor bean providing its own ErrorProcessor takes precedence.
        requestHandler.register(new LoggingErrorProcessor());

        // Register all discovered Processor beans
        var processorInstances = isDefault
                ? container.select(Processor.class)
                : container.select(Processor.class, Identifier.Literal.of(serviceName));
        if (!processorInstances.isUnsatisfied()) {
            processorInstances.forEach(requestHandler::register);
        }

        return requestHandler;
    }
}
