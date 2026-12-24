/*
 * Copyright 2026 SiteNetSoft
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sitenetsoft.olinguito.server.adapter.servlet.javax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.util.List;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.sitenetsoft.olinguito.commons.api.edmx.EdmxReference;
import org.sitenetsoft.olinguito.commons.api.edmx.EdmxReferenceInclude;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.ODataRequestHandler;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.tecsvc.ETagSupport;
import org.sitenetsoft.olinguito.server.tecsvc.MetadataETagSupport;
import org.sitenetsoft.olinguito.server.tecsvc.data.DataProvider;
import org.sitenetsoft.olinguito.server.tecsvc.processor.TechnicalActionProcessor;
import org.sitenetsoft.olinguito.server.tecsvc.processor.TechnicalBatchProcessor;
import org.sitenetsoft.olinguito.server.tecsvc.processor.TechnicalEntityProcessor;
import org.sitenetsoft.olinguito.server.tecsvc.processor.TechnicalPrimitiveComplexProcessor;
import org.sitenetsoft.olinguito.server.tecsvc.provider.EdmTechProvider;
import org.sitenetsoft.olinguito.server.tecsvc.provider.SchemaProvider;

/**
 * Boots the technical service in embedded Tomcat 9 (javax.servlet) behind the javax adapter and
 * talks to it over HTTP.
 */
class Tomcat9TripPinSmokeTest {

    private static Tomcat tomcat;
    private static String base;
    private static File baseDir;

    /** The technical service wired the way the Jakarta technical servlet wires it. */
    private static final class TechnicalJavaxServlet extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(final HttpServletRequest request, final HttpServletResponse response)
                throws ServletException, IOException {
            final OData odata = OData.newInstance();
            final EdmxReference reference =
                    new EdmxReference(URI.create("../v4.0/cs02/vocabularies/Org.OData.Core.V1.xml"));
            reference.addInclude(new EdmxReferenceInclude("Org.OData.Core.V1", "Core"));
            final ServiceMetadata serviceMetadata = odata.createServiceMetadata(
                    new EdmTechProvider(), List.of(reference),
                    new MetadataETagSupport("W/\"smoke\""), SchemaProvider.SCHEMA_VERSION);

            final HttpSession session = request.getSession(true);
            DataProvider dataProvider = (DataProvider) session.getAttribute(DataProvider.class.getName());
            if (dataProvider == null) {
                dataProvider = new DataProvider(odata, serviceMetadata.getEdm());
                session.setAttribute(DataProvider.class.getName(), dataProvider);
            }

            final ODataRequestHandler core = odata.createHandler(serviceMetadata);
            final ServletODataAdapter adapter = new ServletODataAdapter(core);
            core.register(new TechnicalEntityProcessor(dataProvider, serviceMetadata));
            core.register(new TechnicalPrimitiveComplexProcessor(dataProvider, serviceMetadata));
            core.register(new TechnicalActionProcessor(dataProvider, serviceMetadata));
            core.register(new TechnicalBatchProcessor(dataProvider));
            core.register(new ETagSupport());
            adapter.process(request, response);
        }
    }

    @BeforeAll
    static void startTomcat() throws Exception {
        baseDir = Files.createTempDirectory("tomcat9-smoke").toFile();
        tomcat = new Tomcat();
        tomcat.setBaseDir(baseDir.getAbsolutePath());
        tomcat.setPort(0);
        tomcat.getConnector();
        final Context context = tomcat.addContext("", baseDir.getAbsolutePath());
        Tomcat.addServlet(context, "technical", new TechnicalJavaxServlet());
        context.addServletMappingDecoded("/odata/*", "technical");
        tomcat.start();
        base = "http://localhost:" + tomcat.getConnector().getLocalPort() + "/odata";
    }

    @AfterAll
    static void stopTomcat() throws Exception {
        if (tomcat != null) {
            tomcat.stop();
            tomcat.destroy();
        }
        if (baseDir != null) {
            try (var paths = Files.walk(baseDir.toPath())) {
                paths.sorted(java.util.Comparator.reverseOrder()).map(java.nio.file.Path::toFile)
                        .forEach(File::delete);
            }
        }
    }

    private static HttpResponse<String> get(final String path) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(base + path)).header("Accept", "application/json,application/xml")
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void metadataIsServedAsXml() throws Exception {
        final HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(base + "/$metadata")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/xml"),
                response.headers().toString());
        assertTrue(response.body().contains("Edmx"));
    }

    @Test
    void filteredAndLimitedEntitySetReturnsTwoEntities() throws Exception {
        final HttpResponse<String> response = get("/ESAllPrim?$top=2&$filter=PropertyInt16%20gt%200");
        assertEquals(200, response.statusCode(), response.body());
        final String body = response.body();
        int entities = 0;
        for (int at = body.indexOf("\"PropertyInt16\""); at >= 0; at = body.indexOf("\"PropertyInt16\"", at + 1)) {
            entities++;
        }
        assertEquals(2, entities, body);
    }

    @Test
    void malformedFilterIsABadRequest() throws Exception {
        final HttpResponse<String> response = get("/ESAllPrim?$filter=(((((");
        assertEquals(400, response.statusCode(), response.body());
    }
}
