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
 * Copyright 2026 SiteNetSoft - key predicate of a navigation with a partner and no referential constraint
 */
package org.sitenetsoft.olinguito.server.core.uri.parser;

import java.util.Collections;
import java.util.List;

import org.sitenetsoft.olinguito.commons.api.edm.Edm;
import org.sitenetsoft.olinguito.commons.api.edm.FullQualifiedName;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlAbstractEdmProvider;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntityContainer;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntityContainerInfo;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntitySet;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlEntityType;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlNavigationProperty;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlNavigationPropertyBinding;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlProperty;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlPropertyRef;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlSchema;
import org.sitenetsoft.olinguito.commons.api.ex.ODataException;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.core.uri.testutil.TestUriValidator;
import org.junit.jupiter.api.Test;

/**
 * A bare key literal addresses the single key property that no referential constraint covers. Where two
 * or more key properties are open, the literal is not enough.
 */
class UnconstrainedPartnerKeyTest {

  private static final String NS = "ns.pk";
  private static final FullQualifiedName ETA = new FullQualifiedName(NS, "ETA");
  private static final FullQualifiedName ETB = new FullQualifiedName(NS, "ETB");
  private static final FullQualifiedName CONTAINER = new FullQualifiedName(NS, "Container");

  private final TestUriValidator uri = new TestUriValidator().setEdm(
      OData.newInstance().createServiceMetadata(new Provider(), Collections.emptyList()).getEdm());

  @Test
  void bareLiteralWithTwoUnconstrainedKeyPropertiesIsRejected() {
    uri.runEx("ESA(1)/Bs('x')").isExSemantic(UriParserSemanticException.MessageKeys.WRONG_NUMBER_OF_KEY_PROPERTIES);
  }

  @Test
  void namedKeyPropertiesAreAccepted() throws Exception {
    uri.run("ESA(1)/Bs(K1='x',K2='y')");
  }

  private static final class Provider extends CsdlAbstractEdmProvider {
    @Override
    public List<CsdlSchema> getSchemas() throws ODataException {
      return List.of(new CsdlSchema().setNamespace(NS)
          .setEntityTypes(List.of(getEntityType(ETA), getEntityType(ETB)))
          .setEntityContainer(getEntityContainer()));
    }

    @Override
    public CsdlEntityType getEntityType(final FullQualifiedName name) throws ODataException {
      if (ETA.equals(name)) {
        return new CsdlEntityType().setName("ETA")
            .setKey(List.of(new CsdlPropertyRef().setName("Id")))
            .setProperties(List.of(new CsdlProperty().setName("Id").setType("Edm.Int32").setNullable(false)))
            .setNavigationProperties(List.of(new CsdlNavigationProperty().setName("Bs").setType(ETB)
                .setCollection(true).setPartner("A")));
      } else if (ETB.equals(name)) {
        return new CsdlEntityType().setName("ETB")
            .setKey(List.of(new CsdlPropertyRef().setName("K1"), new CsdlPropertyRef().setName("K2")))
            .setProperties(List.of(
                new CsdlProperty().setName("K1").setType("Edm.String").setNullable(false),
                new CsdlProperty().setName("K2").setType("Edm.String").setNullable(false)))
            .setNavigationProperties(List.of(new CsdlNavigationProperty().setName("A").setType(ETA)
                .setPartner("Bs")));
      }
      return null;
    }

    @Override
    public CsdlEntityContainer getEntityContainer() throws ODataException {
      return new CsdlEntityContainer().setName("Container")
          .setEntitySets(List.of(getEntitySet(CONTAINER, "ESA"), getEntitySet(CONTAINER, "ESB")));
    }

    @Override
    public CsdlEntitySet getEntitySet(final FullQualifiedName container, final String name) throws ODataException {
      if ("ESA".equals(name)) {
        return new CsdlEntitySet().setName("ESA").setType(ETA).setNavigationPropertyBindings(
            List.of(new CsdlNavigationPropertyBinding().setPath("Bs").setTarget("ESB")));
      } else if ("ESB".equals(name)) {
        return new CsdlEntitySet().setName("ESB").setType(ETB).setNavigationPropertyBindings(
            List.of(new CsdlNavigationPropertyBinding().setPath("A").setTarget("ESA")));
      }
      return null;
    }

    @Override
    public CsdlEntityContainerInfo getEntityContainerInfo(final FullQualifiedName name) throws ODataException {
      return name == null || CONTAINER.equals(name) ?
          new CsdlEntityContainerInfo().setContainerName(CONTAINER) : null;
    }
  }
}
