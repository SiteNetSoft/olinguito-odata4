/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * Copyright 2026 SiteNetSoft
 */
package org.sitenetsoft.olinguito.server.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.sitenetsoft.olinguito.server.api.ODataRequest;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.core.requests.DataRequest;

class ServiceRequestParseLinkTest {

  /** A service root with an encoded character: the link path and the service path are both raw. */
  @Test
  void linkUnderEncodedServiceRootResolves() throws Exception {
    final MetadataParser parser = new MetadataParser();
    parser.useLocalCoreVocabularies(true);
    parser.implicitlyLoadCoreVocabularies(true);
    final ServiceMetadata metadata;
    try (InputStream in = getClass().getClassLoader().getResourceAsStream("trippin.xml")) {
      metadata = parser.buildServiceMetadata(new InputStreamReader(in, StandardCharsets.UTF_8));
    }
    final ODataRequest odRequest = new ODataRequest();
    odRequest.setRawBaseUri("http://localhost/my%20svc");
    final DataRequest request = new DataRequest(OData4Impl.newInstance(), metadata);
    request.setODataRequest(odRequest);

    final DataRequest link = request.parseLink(new URI("http://localhost/my%20svc/People('russelwhyte')"));

    assertEquals("People", link.getEntitySet().getName());
    assertEquals("'russelwhyte'", link.getKeyPredicates().get(0).getText());
  }
}
