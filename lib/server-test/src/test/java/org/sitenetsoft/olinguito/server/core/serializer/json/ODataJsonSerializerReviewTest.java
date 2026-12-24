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
 * Copyright 2026 SiteNetSoft - JSON serializer review (2026-12-16): payload shape and robustness
 */
package org.sitenetsoft.olinguito.server.core.serializer.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.sitenetsoft.olinguito.commons.api.data.Annotation;
import org.sitenetsoft.olinguito.commons.api.data.ComplexValue;
import org.sitenetsoft.olinguito.commons.api.data.ContextURL;
import org.sitenetsoft.olinguito.commons.api.data.ContextURL.Suffix;
import org.sitenetsoft.olinguito.commons.api.data.Delta;
import org.sitenetsoft.olinguito.commons.api.data.Entity;
import org.sitenetsoft.olinguito.commons.api.data.EntityCollection;
import org.sitenetsoft.olinguito.commons.api.data.EntityIterator;
import org.sitenetsoft.olinguito.commons.api.data.Link;
import org.sitenetsoft.olinguito.commons.api.data.Property;
import org.sitenetsoft.olinguito.commons.api.data.ValueType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmComplexType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntityContainer;
import org.sitenetsoft.olinguito.commons.api.edm.EdmEntitySet;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeKind;
import org.sitenetsoft.olinguito.commons.api.edm.FullQualifiedName;
import org.sitenetsoft.olinguito.commons.api.edm.provider.CsdlTypeDefinition;
import org.sitenetsoft.olinguito.commons.api.format.ContentType;
import org.sitenetsoft.olinguito.commons.core.edm.EdmTypeDefinitionImpl;
import org.sitenetsoft.olinguito.commons.core.edm.primitivetype.EdmPrimitiveTypeFactory;
import org.sitenetsoft.olinguito.server.api.OData;
import org.sitenetsoft.olinguito.server.api.ODataContent;
import org.sitenetsoft.olinguito.server.api.ServiceMetadata;
import org.sitenetsoft.olinguito.server.api.serializer.ComplexSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.EdmAssistedSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.EntityCollectionSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.EntitySerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.ODataSerializer;
import org.sitenetsoft.olinguito.server.api.serializer.PrimitiveSerializerOptions;
import org.sitenetsoft.olinguito.server.api.serializer.SerializerException;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.ComputeOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.apply.ComputeExpression;
import org.sitenetsoft.olinguito.server.core.ODataWritableContent;
import org.sitenetsoft.olinguito.server.core.serializer.ExpandSelectMock;
import org.sitenetsoft.olinguito.server.tecsvc.MetadataETagSupport;
import org.sitenetsoft.olinguito.server.tecsvc.provider.EdmTechProvider;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Pins the fixes of the 2026-12-16 review of the JSON serializer
 * (docs/superpowers/reviews/2026-12-16-server-core-json-serializer.md). Every payload is parsed
 * with duplicate-key detection, because a client that reads the payload with a JSON parser sees
 * exactly what these tests see.
 */
class ODataJsonSerializerReviewTest {

  private static final OData odata = OData.newInstance();
  private static final ServiceMetadata metadata = odata.createServiceMetadata(
      new EdmTechProvider(), Collections.emptyList(), new MetadataETagSupport("W/\"metadataETag\""));
  private static final EdmEntityContainer entityContainer = metadata.getEdm().getEntityContainer();
  private static final ObjectMapper STRICT =
      new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

  private final ODataSerializer serializer = new ODataJsonSerializer(ContentType.JSON);
  private final ODataSerializer serializerFull = new ODataJsonSerializer(ContentType.JSON_FULL_METADATA);
  private final ODataSerializer serializerIEEE754 = new ODataJsonSerializer(
      ContentType.create(ContentType.JSON, ContentType.PARAMETER_IEEE754_COMPATIBLE, "true"));

  private static JsonNode parse(final String json) throws Exception {
    return STRICT.readTree(json);
  }

  private static boolean isCompleteJson(final String body) {
    try {
      final JsonNode node = STRICT.readTree(body);
      return node != null && !node.isMissingNode();
    } catch (final java.io.IOException e) {
      return false;
    }
  }

  private static String read(final InputStream in) throws Exception {
    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
  }

  // ---------------------------------------------------------------------------------------------
  // NaN / INF / -INF ([OData-JSON] section 7.1)

  @Test
  void doubleAndSingleSpecialValuesAreJsonStrings() throws Exception {
    final EdmPrimitiveType doubleType = EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Double);
    final String json = read(serializer.primitiveCollection(metadata, doubleType,
        new Property("Edm.Double", "Values", ValueType.COLLECTION_PRIMITIVE,
            Arrays.asList(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1.5)),
        PrimitiveSerializerOptions.with().contextURL(ContextURL.with().type(doubleType).asCollection().build())
            .build()).getContent());
    final JsonNode value = parse(json).get("value");
    assertEquals("NaN", value.get(0).textValue());
    assertEquals("INF", value.get(1).textValue());
    assertEquals("-INF", value.get(2).textValue());
    assertEquals(1.5, value.get(3).doubleValue());

    final EdmPrimitiveType singleType = EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.Single);
    final String single = read(serializer.primitive(metadata, singleType,
        new Property("Edm.Single", "Value", ValueType.PRIMITIVE, Float.NaN),
        PrimitiveSerializerOptions.with().contextURL(ContextURL.with().type(singleType).build()).build())
        .getContent());
    assertEquals("NaN", parse(single).get("value").textValue());
  }

  @Test
  void doubleSpecialValueInInstanceAnnotationIsJsonString() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = twoPrim(1, "one");
    final Annotation annotation = new Annotation();
    annotation.setTerm("com.contoso.score");
    annotation.setType("Double");
    annotation.setValue(ValueType.PRIMITIVE, Double.POSITIVE_INFINITY);
    entity.getAnnotations().add(annotation);
    final String json = read(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent());
    assertEquals("INF", parse(json).get("@com.contoso.score").textValue());
  }

  @Test
  void doubleSpecialValueInEdmAssistedSerializerIsJsonString() throws Exception {
    final EntityCollection collection = new EntityCollection();
    collection.getEntities().add(new Entity()
        .addProperty(new Property("Edm.Double", "Value", ValueType.PRIMITIVE, Double.NaN)));
    final String json = read(odata.createEdmAssistedSerializer(ContentType.JSON).entityCollection(metadata, null,
        collection, EdmAssistedSerializerOptions.with()
            .contextURL(ContextURL.with().entitySetOrSingletonOrType("EntitySet").selectList("Value").build())
            .build()).getContent());
    assertEquals("NaN", parse(json).get("value").get(0).get("Value").textValue());
  }

  @Test
  void doubleSpecialValueInDeltaSerializersIsJsonString() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    for (final String version : List.of("4.0", "4.01")) {
      final Delta delta = new Delta();
      final Entity entity = new Entity()
          .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1))
          .addProperty(new Property(null, "PropertyDouble", ValueType.PRIMITIVE, Double.NEGATIVE_INFINITY));
      entity.setId(URI.create("ESAllPrim(1)"));
      delta.getEntities().add(entity);
      final String json = read(odata.createEdmDeltaSerializer(ContentType.JSON, List.of(version))
          .entityCollection(metadata, edmEntitySet.getEntityType(), delta,
              EntityCollectionSerializerOptions.with()
                  .contextURL(ContextURL.with().entitySet(edmEntitySet).build()).build())
          .getContent());
      assertEquals("-INF", parse(json).get("value").get(0).get("PropertyDouble").textValue(), version);
    }
  }

  // ---------------------------------------------------------------------------------------------
  // Type definitions are written as their underlying type ([OData-JSON] section 7.1)

  @Test
  void typeDefinitionValuesAreWrittenAsTheirUnderlyingType() throws Exception {
    final EdmTypeDefinitionImpl tdInt = typeDefinition("TDInt32", EdmPrimitiveTypeKind.Int32);
    assertEquals(5, parse(read(serializer.primitive(metadata, tdInt,
        new Property(null, "P", ValueType.PRIMITIVE, 5),
        PrimitiveSerializerOptions.with().contextURL(ContextURL.with().type(tdInt).build()).build())
        .getContent())).get("value").intValue());

    final EdmTypeDefinitionImpl tdBool = typeDefinition("TDBoolean", EdmPrimitiveTypeKind.Boolean);
    assertTrue(parse(read(serializer.primitive(metadata, tdBool,
        new Property(null, "P", ValueType.PRIMITIVE, true),
        PrimitiveSerializerOptions.with().contextURL(ContextURL.with().type(tdBool).build()).build())
        .getContent())).get("value").isBoolean());

    final EdmTypeDefinitionImpl tdInt64 = typeDefinition("TDInt64", EdmPrimitiveTypeKind.Int64);
    final PrimitiveSerializerOptions int64Options =
        PrimitiveSerializerOptions.with().contextURL(ContextURL.with().type(tdInt64).build()).build();
    final Property int64 = new Property(null, "P", ValueType.PRIMITIVE, 9007199254740993L);
    assertTrue(parse(read(serializer.primitive(metadata, tdInt64, int64, int64Options).getContent()))
        .get("value").isIntegralNumber());
    // IEEE754Compatible=true applies to the underlying Edm.Int64 as well
    assertEquals("9007199254740993", parse(read(serializerIEEE754.primitive(metadata, tdInt64, int64,
        int64Options).getContent())).get("value").textValue());
  }

  private static EdmTypeDefinitionImpl typeDefinition(final String name, final EdmPrimitiveTypeKind underlying) {
    return new EdmTypeDefinitionImpl(metadata.getEdm(), new FullQualifiedName("Review", name),
        new CsdlTypeDefinition().setName(name).setUnderlyingType(underlying.getFullQualifiedName()));
  }

  // ---------------------------------------------------------------------------------------------
  // @odata.id of expanded entities and cycle detection ([OData-JSON] section 4.5.8)

  @Test
  void expandedEntityWithoutIdIsNotMistakenForItsParent() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESAllPrim");
    final Entity parent = allPrim(7);
    final Entity child = twoPrim(7, "child");
    final Link link = new Link();
    link.setTitle("NavPropertyETTwoPrimOne");
    link.setInlineEntity(child);
    parent.getNavigationLinks().add(link);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        ExpandSelectMock.mockExpandItem(edmEntitySet, "NavPropertyETTwoPrimOne")));

    final JsonNode minimal = parse(read(serializer.entity(metadata, edmEntitySet.getEntityType(), parent,
        EntitySerializerOptions.with().expand(expand)
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent()));
    // Same key value, different entity set: the child is a different entity and is written in full.
    assertEquals("child", minimal.get("NavPropertyETTwoPrimOne").get("PropertyString").textValue());

    final Entity parent2 = allPrim(7);
    final Entity child2 = twoPrim(7, "child");
    final Link link2 = new Link();
    link2.setTitle("NavPropertyETTwoPrimOne");
    link2.setInlineEntity(child2);
    parent2.getNavigationLinks().add(link2);
    final JsonNode full = parse(read(serializerFull.entity(metadata, edmEntitySet.getEntityType(), parent2,
        EntitySerializerOptions.with().expand(expand)
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent()));
    assertEquals("ESAllPrim(7)", full.get("@odata.id").textValue());
    // the child's id is computed against the navigation property binding target, ESTwoPrim
    assertEquals("ESTwoPrim(7)", full.get("NavPropertyETTwoPrimOne").get("@odata.id").textValue());
    assertEquals("ESTwoPrim(7)", child2.getId().toASCIIString());
  }

  @Test
  void cyclicExpandOfEntitiesWithoutIdsIsStillDetected() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity a = twoPrim(1, "a");
    final Entity b = allPrim(2);
    final Link toB = new Link();
    toB.setTitle("NavPropertyETAllPrimOne");
    toB.setInlineEntity(b);
    a.getNavigationLinks().add(toB);
    final Link toA = new Link();
    toA.setTitle("NavPropertyETTwoPrimOne");
    toA.setInlineEntity(a);
    b.getNavigationLinks().add(toA);
    // $expand=* at every level: the in-memory graph is cyclic and must not be followed forever.
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        starWithMaxLevels()));
    final JsonNode tree = parse(read(serializer.entity(metadata, edmEntitySet.getEntityType(), a,
        EntitySerializerOptions.with().expand(expand)
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent()));
    final JsonNode backToA = tree.get("NavPropertyETAllPrimOne").get("NavPropertyETTwoPrimOne");
    assertEquals("ESTwoPrim(1)", backToA.get("@odata.id").textValue());
    assertFalse(backToA.has("PropertyString"));
  }

  @Test
  void idlessEntitiesAreCycleCheckedByIdentityNotByTypeAndKey() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    // A type-only context gives no id base and therefore no binding target below it: none of these
    // entities has or gets an id, so the cycle check has nothing but the objects themselves.
    final Entity a = twoPrim(1, "a");
    final Entity b = allPrim(1);
    final Entity c = twoPrim(1, "c");
    final Link aToB = new Link();
    aToB.setTitle("NavPropertyETAllPrimOne");
    aToB.setInlineEntity(b);
    a.getNavigationLinks().add(aToB);
    final Link bToC = new Link();
    bToC.setTitle("NavPropertyETTwoPrimOne");
    bToC.setInlineEntity(c);
    b.getNavigationLinks().add(bToC);
    final Link cToB = new Link();
    cToB.setTitle("NavPropertyETAllPrimOne");
    cToB.setInlineEntity(b);
    c.getNavigationLinks().add(cToB);
    final ExpandOption expand = ExpandSelectMock.mockExpandOption(Collections.singletonList(
        starWithMaxLevels()));
    final JsonNode tree = parse(read(serializer.entity(metadata, edmEntitySet.getEntityType(), a,
        EntitySerializerOptions.with().expand(expand)
            .contextURL(ContextURL.with().type(edmEntitySet.getEntityType()).build()).build())
        .getContent()));
    // c has a's type and key but is a different entity: it is written in full, not cut as a cycle
    final JsonNode grandchild = tree.get("NavPropertyETAllPrimOne").get("NavPropertyETTwoPrimOne");
    assertEquals("c", grandchild.get("PropertyString").textValue());
    // c -> b is a genuine cycle (the same object): cut, written as a reference
    final JsonNode backToB = grandchild.get("NavPropertyETAllPrimOne");
    assertTrue(backToB.get("@odata.id").isNull(), backToB.toString());
    assertFalse(backToB.has("PropertyInt16"), backToB.toString());
    assertNull(a.getId());
    assertNull(c.getId());
  }

  private static org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandItem starWithMaxLevels() {
    final org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandItem star =
        Mockito.mock(org.sitenetsoft.olinguito.server.api.uri.queryoption.ExpandItem.class);
    Mockito.when(star.isStar()).thenReturn(true);
    final org.sitenetsoft.olinguito.server.api.uri.queryoption.LevelsExpandOption levels =
        Mockito.mock(org.sitenetsoft.olinguito.server.api.uri.queryoption.LevelsExpandOption.class);
    Mockito.when(levels.isMax()).thenReturn(true);
    Mockito.when(star.getLevelsOption()).thenReturn(levels);
    return star;
  }

  @Test
  void entityTypedContextDoesNotProduceTypeNameIds() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EntityCollection collection = new EntityCollection();
    final Entity entity = twoPrim(3, "x");
    collection.getEntities().add(entity);
    // e.g. a function import returning Collection(ETTwoPrim) without an entity set: not addressable
    final JsonNode tree = parse(read(serializerFull.entityCollection(metadata, edmEntitySet.getEntityType(),
        collection, EntityCollectionSerializerOptions.with()
            .contextURL(ContextURL.with().type(edmEntitySet.getEntityType()).asCollection().build()).build())
        .getContent()));
    final JsonNode id = tree.get("value").get(0).get("@odata.id");
    assertNotNull(id);
    assertTrue(id.isNull(), "a transient entity has a null id, not a type-name id: " + id);
  }

  // ---------------------------------------------------------------------------------------------
  // @odata.type at metadata=full ([OData-JSON] section 4.5.3)

  @Test
  void fullMetadataTypeOfAnEntityWithoutTypeNameIsTheDeclaredType() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = twoPrim(1, "one");
    final JsonNode tree = parse(read(serializerFull.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent()));
    assertEquals("#olingo.odata.test1.ETTwoPrim", tree.get("@odata.type").textValue());
  }

  @Test
  void fullMetadataEntityAnnotationTypeDoesNotReplaceTheEntityType() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = twoPrim(1, "one");
    entity.setType("olingo.odata.test1.ETTwoPrim");
    final Annotation annotation = new Annotation();
    annotation.setTerm("com.contoso.display.highlight");
    annotation.setType("Boolean");
    annotation.setValue(ValueType.PRIMITIVE, true);
    entity.getAnnotations().add(annotation);
    // the parser rejects duplicate keys: before the fix the entity carried two "@odata.type" members
    final JsonNode tree = parse(read(serializerFull.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent()));
    assertEquals("#olingo.odata.test1.ETTwoPrim", tree.get("@odata.type").textValue());
    assertEquals("#Boolean", tree.get("@com.contoso.display.highlight@odata.type").textValue());
    assertTrue(tree.get("@com.contoso.display.highlight").booleanValue());
  }

  // ---------------------------------------------------------------------------------------------
  // deltaLink only on the last page ([OData-JSON] section 4.5.6, [OData-Protocol] section 11.3)

  @Test
  void deltaLinkIsNotWrittenNextToANextLink() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final EntityCollection collection = new EntityCollection();
    collection.getEntities().add(twoPrim(1, "one"));
    collection.setNext(URI.create("ESTwoPrim?%24skiptoken=1%2A2"));
    collection.setDeltaLink(URI.create("ESTwoPrim?%24deltatoken=42"));
    JsonNode tree = parse(read(serializer.entityCollection(metadata, edmEntitySet.getEntityType(), collection,
        EntityCollectionSerializerOptions.with().contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .build()).getContent()));
    assertEquals("ESTwoPrim?%24skiptoken=1%2A2", tree.get("@odata.nextLink").textValue());
    assertFalse(tree.has("@odata.deltaLink"));

    collection.setNext(null);
    tree = parse(read(serializer.entityCollection(metadata, edmEntitySet.getEntityType(), collection,
        EntityCollectionSerializerOptions.with().contextURL(ContextURL.with().entitySet(edmEntitySet).build())
            .build()).getContent()));
    assertEquals("ESTwoPrim?%24deltatoken=42", tree.get("@odata.deltaLink").textValue());
  }

  @Test
  void edmAssistedDeltaLinkIsNotWrittenNextToANextLink() throws Exception {
    final EntityCollection collection = new EntityCollection();
    collection.getEntities().add(new Entity()
        .addProperty(new Property("Edm.String", "Value", ValueType.PRIMITIVE, "x")));
    collection.setNext(URI.create("EntitySet?%24skiptoken=2"));
    collection.setDeltaLink(URI.create("EntitySet?%24deltatoken=42"));
    final EdmAssistedSerializerOptions options = EdmAssistedSerializerOptions.with()
        .contextURL(ContextURL.with().entitySetOrSingletonOrType("EntitySet").selectList("Value").build())
        .build();
    JsonNode tree = parse(read(odata.createEdmAssistedSerializer(ContentType.JSON)
        .entityCollection(metadata, null, collection, options).getContent()));
    assertEquals("EntitySet?%24skiptoken=2", tree.get("@odata.nextLink").textValue());
    assertFalse(tree.has("@odata.deltaLink"));

    collection.setNext(null);
    tree = parse(read(odata.createEdmAssistedSerializer(ContentType.JSON)
        .entityCollection(metadata, null, collection, options).getContent()));
    assertEquals("EntitySet?%24deltatoken=42", tree.get("@odata.deltaLink").textValue());
  }

  // ---------------------------------------------------------------------------------------------
  // Streaming

  @Test
  void streamedCollectionWritesComputedProperties() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Entity entity = twoPrim(1, "one");
    entity.addProperty(new Property("Edm.Int32", "Computed", ValueType.PRIMITIVE, 5));
    final ComputeExpression expression = Mockito.mock(ComputeExpression.class);
    Mockito.when(expression.getAlias()).thenReturn("Computed");
    final ComputeOption compute = Mockito.mock(ComputeOption.class);
    Mockito.when(compute.getExpressions()).thenReturn(Collections.singletonList(expression));
    final EntityCollectionSerializerOptions options = EntityCollectionSerializerOptions.with()
        .contextURL(ContextURL.with().entitySet(edmEntitySet).build()).compute(compute).build();

    final EntityCollection collection = new EntityCollection();
    collection.getEntities().add(entity);
    final JsonNode buffered = parse(read(new ODataJsonSerializer(ContentType.JSON).entityCollection(metadata,
        edmEntitySet.getEntityType(), collection, options).getContent()));
    assertEquals(5, buffered.get("value").get(0).get("Computed").intValue());

    final ODataContent content = new ODataJsonSerializer(ContentType.JSON).entityCollectionStreamed(metadata,
        edmEntitySet.getEntityType(), iterator(entity), options).getODataContent();
    final ByteArrayOutputStream out = new ByteArrayOutputStream();
    content.write(out);
    final JsonNode streamed = parse(out.toString(StandardCharsets.UTF_8));
    assertEquals(5, streamed.get("value").get(0).get("Computed").intValue());
  }

  @Test
  void streamedResultsWithoutContextUrlFailBeforeAnythingIsSent() {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    // Thrown when the processor asks for the result, while the handler can still map it to an
    // error response - not later, inside write(), after the 200 status line is on the wire.
    SerializerException e = assertThrows(SerializerException.class, () -> serializer.entityCollectionStreamed(
        metadata, edmEntitySet.getEntityType(), iterator(twoPrim(1, "one")),
        EntityCollectionSerializerOptions.with().build()));
    assertEquals(SerializerException.MessageKeys.NO_CONTEXT_URL, e.getMessageKey());
    e = assertThrows(SerializerException.class, () -> serializer.entityCollectionStreamed(
        metadata, edmEntitySet.getEntityType(), iterator(twoPrim(1, "one")), null));
    assertEquals(SerializerException.MessageKeys.NO_CONTEXT_URL, e.getMessageKey());
    final EdmPrimitiveType stringType = EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.String);
    e = assertThrows(SerializerException.class, () -> serializer.primitiveCollectionStreamed(
        metadata, stringType, null, PrimitiveSerializerOptions.with().build()));
    assertEquals(SerializerException.MessageKeys.NO_CONTEXT_URL, e.getMessageKey());
    final EdmComplexType complexType = metadata.getEdm().getComplexType(
        new FullQualifiedName("olingo.odata.test1", "CTTwoPrim"));
    e = assertThrows(SerializerException.class, () -> serializer.complexCollectionStreamed(
        metadata, complexType, null, ComplexSerializerOptions.with().build()));
    assertEquals(SerializerException.MessageKeys.NO_CONTEXT_URL, e.getMessageKey());
  }

  @Test
  void streamedErrorWithoutCallbackIsLogged() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESTwoPrim");
    final Logger logger = Logger.getLogger(ODataWritableContent.class.getName());
    final List<LogRecord> records = Collections.synchronizedList(new ArrayList<>());
    final Handler handler = new Handler() {
      @Override
      public void publish(final LogRecord logRecord) {
        records.add(logRecord);
      }

      @Override
      public void flush() {
        // nothing buffered
      }

      @Override
      public void close() {
        // nothing to release
      }
    };
    logger.addHandler(handler);
    try {
      // the second entity lacks its non-nullable key: MISSING_PROPERTY in the middle of the stream
      final ODataContent content = serializer.entityCollectionStreamed(metadata, edmEntitySet.getEntityType(),
          iterator(twoPrim(1, "one"), new Entity()),
          EntityCollectionSerializerOptions.with().contextURL(ContextURL.with().entitySet(edmEntitySet).build())
              .build()).getODataContent();
      final ByteArrayOutputStream out = new ByteArrayOutputStream();
      content.write(out);
      // the in-stream error leaves the payload incomplete ([OData-Protocol] section 9.4) ...
      assertFalse(isCompleteJson(out.toString(StandardCharsets.UTF_8)));
      // ... and is no longer swallowed silently
      assertTrue(records.stream().anyMatch(r -> r.getLevel().intValue() >= Level.SEVERE.intValue()
          && r.getThrown() instanceof SerializerException), "records: " + records);
    } finally {
      logger.removeHandler(handler);
    }
  }

  private static EntityIterator iterator(final Entity... entities) {
    final Iterator<Entity> inner = Arrays.asList(entities).iterator();
    return new EntityIterator() {
      @Override
      public boolean hasNext() {
        return inner.hasNext();
      }

      @Override
      public Entity next() {
        return inner.next();
      }
    };
  }

  // ---------------------------------------------------------------------------------------------
  // Complex collections

  @Test
  void complexCollectionWithNullElementAndBadTypeNames() throws Exception {
    final EdmComplexType ctTwoPrim = metadata.getEdm().getComplexType(
        new FullQualifiedName("olingo.odata.test1", "CTTwoPrim"));
    final ComplexValue value = new ComplexValue();
    value.getValue().add(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1));
    value.getValue().add(new Property(null, "PropertyString", ValueType.PRIMITIVE, "x"));
    final ComplexSerializerOptions options = ComplexSerializerOptions.with()
        .contextURL(ContextURL.with().type(ctTwoPrim).asCollection().build()).build();

    final JsonNode tree = parse(read(serializer.complexCollection(metadata, ctTwoPrim,
        new Property(null, "Coll", ValueType.COLLECTION_COMPLEX, Arrays.asList(value, null)), options)
        .getContent()));
    assertEquals("x", tree.get("value").get(0).get("PropertyString").textValue());
    assertTrue(tree.get("value").get(1).isNull());

    final ComplexValue unknown = new ComplexValue();
    unknown.setTypeName("olingo.odata.test1.NoSuchType");
    SerializerException e = assertThrows(SerializerException.class, () -> serializer.complexCollection(
        metadata, ctTwoPrim, new Property(null, "Coll", ValueType.COLLECTION_COMPLEX, List.of(unknown)),
        options));
    assertEquals(SerializerException.MessageKeys.UNKNOWN_TYPE, e.getMessageKey());

    final ComplexValue unrelated = new ComplexValue();
    unrelated.setTypeName("olingo.odata.test1.CTAllPrim");
    e = assertThrows(SerializerException.class, () -> serializer.complexCollection(
        metadata, ctTwoPrim, new Property(null, "Coll", ValueType.COLLECTION_COMPLEX, List.of(unrelated)),
        options));
    assertEquals(SerializerException.MessageKeys.WRONG_BASE_TYPE, e.getMessageKey());
  }

  // ---------------------------------------------------------------------------------------------
  // Entity references ([OData-JSON] section 14) and media links

  @Test
  void entityReferenceCarriesNoEtagOrMediaControlInformation() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMedia");
    final Entity entity = new Entity()
        .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1));
    entity.setId(URI.create("ESMedia(1)"));
    entity.setETag("W/\"1\"");
    entity.setMediaETag("W/\"m1\"");
    entity.setMediaContentType("image/png");
    final JsonNode tree = parse(read(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with().writeOnlyReferences(true)
            .contextURL(ContextURL.with().suffix(Suffix.REFERENCE).build()).build())
        .getContent()));
    assertEquals("ESMedia(1)", tree.get("@odata.id").textValue());
    assertFalse(tree.has("@odata.etag"), tree.toString());
    assertFalse(tree.has("@odata.mediaEtag"), tree.toString());
    assertFalse(tree.has("@odata.mediaContentType"), tree.toString());
  }

  @Test
  void mediaReadLinkIsAsciiEncoded() throws Exception {
    final EdmEntitySet edmEntitySet = entityContainer.getEntitySet("ESMedia");
    final Entity entity = new Entity()
        .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) 1));
    entity.setId(URI.create("ESMedia(1)"));
    entity.setMediaContentSource(new URI("http", "media.example", "/päth", null));
    final JsonNode tree = parse(read(serializer.entity(metadata, edmEntitySet.getEntityType(), entity,
        EntitySerializerOptions.with()
            .contextURL(ContextURL.with().entitySet(edmEntitySet).suffix(Suffix.ENTITY).build()).build())
        .getContent()));
    assertEquals("http://media.example/p%C3%A4th", tree.get("@odata.mediaReadLink").textValue());
  }

  // ---------------------------------------------------------------------------------------------
  // Error messages

  @Test
  void wrongPropertyValueMessageDoesNotEchoTheValue() {
    final EdmPrimitiveType stringType = EdmPrimitiveTypeFactory.getInstance(EdmPrimitiveTypeKind.String);
    final SerializerException e = assertThrows(SerializerException.class, () -> serializer.primitive(metadata,
        stringType, new Property(null, "Secret", ValueType.PRIMITIVE, "hunter2-the-stored-value"),
        PrimitiveSerializerOptions.with().maxLength(3)
            .contextURL(ContextURL.with().type(stringType).build()).build()));
    assertEquals(SerializerException.MessageKeys.WRONG_PROPERTY_VALUE, e.getMessageKey());
    final String clientMessage = e.getTranslatedMessage(Locale.ROOT).getMessage();
    assertTrue(clientMessage.contains("Secret"), clientMessage);
    assertFalse(clientMessage.contains("hunter2"), clientMessage);
  }

  // ---------------------------------------------------------------------------------------------

  private static Entity twoPrim(final int key, final String string) {
    return new Entity()
        .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) key))
        .addProperty(new Property(null, "PropertyString", ValueType.PRIMITIVE, string));
  }

  private static Entity allPrim(final int key) {
    return new Entity()
        .addProperty(new Property(null, "PropertyInt16", ValueType.PRIMITIVE, (short) key));
  }
}
