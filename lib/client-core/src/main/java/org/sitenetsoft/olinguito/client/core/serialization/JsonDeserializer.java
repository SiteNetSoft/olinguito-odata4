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
 * Copyright 2026 SiteNetSoft - Fixed deprecated API usages
 * Copyright 2026 SiteNetSoft - Modernized instanceof to pattern matching
 * Copyright 2026 SiteNetSoft - Read collection members that are GeoJSON objects as geospatial values
 * Copyright 2026 SiteNetSoft - Client review fixes (2026-12): shared JSON parser with explicit nesting limit
 */
package org.sitenetsoft.olinguito.client.core.serialization;

import java.io.IOException;
import java.io.InputStream;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.sitenetsoft.olinguito.client.api.data.ResWrap;
import org.sitenetsoft.olinguito.client.api.serialization.ODataDeserializer;
import org.sitenetsoft.olinguito.client.api.serialization.ODataDeserializerException;
import org.sitenetsoft.olinguito.commons.api.Constants;
import org.sitenetsoft.olinguito.commons.api.data.Annotatable;
import org.sitenetsoft.olinguito.commons.api.data.Annotation;
import org.sitenetsoft.olinguito.commons.api.data.ComplexValue;
import org.sitenetsoft.olinguito.commons.api.data.Entity;
import org.sitenetsoft.olinguito.commons.api.data.EntityCollection;
import org.sitenetsoft.olinguito.commons.api.data.Link;
import org.sitenetsoft.olinguito.commons.api.data.Linked;
import org.sitenetsoft.olinguito.commons.api.data.Property;
import org.sitenetsoft.olinguito.commons.api.data.PropertyType;
import org.sitenetsoft.olinguito.commons.api.data.Valuable;
import org.sitenetsoft.olinguito.commons.api.data.ValueType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeException;
import org.sitenetsoft.olinguito.commons.api.edm.EdmPrimitiveTypeKind;
import org.sitenetsoft.olinguito.commons.api.edm.geo.Geospatial;
import org.sitenetsoft.olinguito.commons.api.ex.ODataError;
import org.sitenetsoft.olinguito.commons.core.edm.EdmTypeInfo;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.ObjectCodec;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class JsonDeserializer implements ODataDeserializer {

  /**
   * Deepest JSON nesting a payload may have. The tree walk below recurses once per level
   * (value, complex value, inline entity), so the depth is bounded explicitly instead of relying
   * on the Jackson default, and a hostile document fails with a parse error, not a stack overflow.
   */
  public static final int MAX_NESTING_DEPTH = 1000;

  /** One shared, thread-safe mapper; it is the codec of every parser this package creates. */
  private static final ObjectMapper MAPPER = new ObjectMapper(JsonFactory.builder()
      .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(MAX_NESTING_DEPTH).build())
      .build());

  /**
   * Creates a parser with the client's read constraints and a tree codec.
   *
   * @param input the payload
   * @return a parser over the payload
   * @throws IOException if the parser cannot be created
   */
  public static JsonParser createParser(final InputStream input) throws IOException {
    return MAPPER.getFactory().createParser(input);
  }

  /**
   * Reads a whole document as a tree with the client's read constraints.
   *
   * @param input the document
   * @return the tree ({@code MissingNode} for empty input, as {@code ObjectMapper.readTree})
   * @throws IOException if the document cannot be read or breaks a read constraint
   */
  public static JsonNode readTree(final InputStream input) throws IOException {
    return MAPPER.readTree(input);
  }

  protected final Pattern CUSTOM_ANNOTATION = Pattern.compile("(.+)@(.+)\\.(.+)");

  protected final boolean serverMode;

  private JsonGeoValueDeserializer geoDeserializer;

  private JsonParser parser;

  public JsonDeserializer(final boolean serverMode) {
    this.serverMode = serverMode;
  }

  private JsonGeoValueDeserializer getGeoDeserializer() {
    if (geoDeserializer == null) {
      geoDeserializer = new JsonGeoValueDeserializer();
    }
    return geoDeserializer;
  }

  protected String getJSONAnnotation(final String string) {
    return string.startsWith("@") ? string : "@" + string;
  }

  protected String getTitle(final Map.Entry<String, JsonNode> entry) {
    return entry.getKey().substring(0, entry.getKey().indexOf('@'));
  }

  protected String setInline(final String name, final String suffix, final JsonNode tree,
      final ObjectCodec codec, final Link link) throws IOException {

    final String entityNamePrefix = name.substring(0, name.indexOf(suffix));

    Integer count = null;
    if (tree.hasNonNull(entityNamePrefix+Constants.JSON_COUNT)) {
      count = tree.get(entityNamePrefix+Constants.JSON_COUNT).asInt();
    }        
    
    if (tree.has(entityNamePrefix)) {
      final JsonNode inline = tree.path(entityNamePrefix);
      JsonEntityDeserializer entityDeserializer = new JsonEntityDeserializer(serverMode);

      if (inline instanceof ObjectNode) {
        link.setType(Constants.ENTITY_NAVIGATION_LINK_TYPE);
        link.setInlineEntity(entityDeserializer.doDeserialize(inline.traverse(codec)).getPayload());

      } else if (inline instanceof ArrayNode) {
        link.setType(Constants.ENTITY_SET_NAVIGATION_LINK_TYPE);

        final EntityCollection entitySet = new EntityCollection();
        if (count != null) {
          entitySet.setCount(count);
        }
        for (final Iterator<JsonNode> entries = inline.elements(); entries.hasNext();) {
          entitySet.getEntities().add(entityDeserializer.doDeserialize(entries.next().traverse(codec)).getPayload());
        }

        link.setInlineEntitySet(entitySet);
      }
    }
    return entityNamePrefix;
  }

  protected void links(final Map.Entry<String, JsonNode> field, final Linked linked, final Set<String> toRemove,
      final JsonNode tree, final ObjectCodec codec) throws IOException {
    if (serverMode) {
      serverLinks(field, linked, toRemove, tree, codec);
    } else {
      clientLinks(field, linked, toRemove, tree, codec);
    }
  }

  private void clientLinks(final Map.Entry<String, JsonNode> field, final Linked linked, final Set<String> toRemove,
      final JsonNode tree, final ObjectCodec codec) throws IOException {

    if (field.getKey().endsWith(Constants.JSON_NAVIGATION_LINK)) {
      final Link link = new Link();
      link.setTitle(getTitle(field));
      link.setRel(Constants.NS_NAVIGATION_LINK_REL + getTitle(field));

      if (field.getValue().isValueNode()) {
        link.setHref(field.getValue().textValue());
        link.setType(Constants.ENTITY_NAVIGATION_LINK_TYPE);
      }

      linked.getNavigationLinks().add(link);

      toRemove.add(field.getKey());
      toRemove.add(setInline(field.getKey(), Constants.JSON_NAVIGATION_LINK, tree, codec, link));
    } else if (field.getKey().endsWith(Constants.JSON_ASSOCIATION_LINK)) {
      final Link link = new Link();
      link.setTitle(getTitle(field));
      link.setRel(Constants.NS_ASSOCIATION_LINK_REL + getTitle(field));
      link.setHref(field.getValue().textValue());
      link.setType(Constants.ASSOCIATION_LINK_TYPE);
      linked.getAssociationLinks().add(link);

      toRemove.add(field.getKey());
    }
  }

  private void serverLinks(final Map.Entry<String, JsonNode> field, final Linked linked, final Set<String> toRemove,
      final JsonNode tree, final ObjectCodec codec) throws IOException {

    if (field.getKey().endsWith(Constants.JSON_BIND_LINK_SUFFIX)
        || field.getKey().endsWith(Constants.JSON_NAVIGATION_LINK)) {

      if (field.getValue().isValueNode()) {
        final String suffix = field.getKey().replaceAll("^.*@", "@");

        final Link link = new Link();
        link.setTitle(getTitle(field));
        link.setRel(Constants.NS_NAVIGATION_LINK_REL + getTitle(field));
        link.setHref(field.getValue().textValue());
        link.setType(Constants.ENTITY_NAVIGATION_LINK_TYPE);
        linked.getNavigationLinks().add(link);

        toRemove.add(setInline(field.getKey(), suffix, tree, codec, link));
      } else if (field.getValue().isArray()) {
        for (final Iterator<JsonNode> itor = field.getValue().elements(); itor.hasNext();) {
          final JsonNode node = itor.next();

          final Link link = new Link();
          link.setTitle(getTitle(field));
          link.setRel(Constants.NS_NAVIGATION_LINK_REL + getTitle(field));
          link.setHref(node.asText());
          link.setType(Constants.ENTITY_SET_NAVIGATION_LINK_TYPE);
          linked.getNavigationLinks().add(link);
          toRemove.add(setInline(field.getKey(), Constants.JSON_BIND_LINK_SUFFIX, tree, codec, link));
        }
      }
      toRemove.add(field.getKey());
    }
  }

  private Map.Entry<PropertyType, EdmTypeInfo> guessPropertyType(final JsonNode node) {
    PropertyType type;
    String typeExpression = null;

    if (node.isValueNode() || node.isNull()) {
      type = PropertyType.PRIMITIVE;
      typeExpression = guessPrimitiveTypeKind(node).getFullQualifiedName().toString();
    } else if (node.isArray()) {
      type = PropertyType.COLLECTION;
      if (node.has(0) && node.get(0).isValueNode()) {
        typeExpression = "Collection(" + guessPrimitiveTypeKind(node.get(0)) + ')';
      }
    } else if (node.isObject()) {
      if (node.has(Constants.ATTR_TYPE)) {
        type = PropertyType.PRIMITIVE;
        typeExpression = "Edm.Geography" + node.get(Constants.ATTR_TYPE).asText();
      } else {
        type = PropertyType.COMPLEX;
      }
    } else {
      type = PropertyType.EMPTY;
    }

    final EdmTypeInfo typeInfo = typeExpression == null ? null :
      new EdmTypeInfo.Builder().setTypeExpression(typeExpression).build();
    return new SimpleEntry<>(type, typeInfo);
  }

  private EdmPrimitiveTypeKind guessPrimitiveTypeKind(final JsonNode node) {
    return node.isShort() ? EdmPrimitiveTypeKind.Int16 :
      node.isInt() ? EdmPrimitiveTypeKind.Int32 :
        node.isLong() ? EdmPrimitiveTypeKind.Int64 :
          node.isBoolean() ? EdmPrimitiveTypeKind.Boolean :
            node.isFloat() ? EdmPrimitiveTypeKind.Single :
              node.isDouble() ? EdmPrimitiveTypeKind.Double :
                node.isBigDecimal() ? EdmPrimitiveTypeKind.Decimal :
                  EdmPrimitiveTypeKind.String;
  }

  protected void populate(final Annotatable annotatable, final List<Property> properties,
      final ObjectNode tree, final ObjectCodec codec)
          throws IOException, EdmPrimitiveTypeException {

    String type = null;
    Annotation annotation = null;
    for (final Iterator<Map.Entry<String, JsonNode>> itor = tree.properties().iterator(); itor.hasNext();) {
      final Map.Entry<String, JsonNode> field = itor.next();
      final Matcher customAnnotation = CUSTOM_ANNOTATION.matcher(field.getKey());

      if (field.getKey().charAt(0) == '@') {
        final Annotation entityAnnot = new Annotation();
        entityAnnot.setTerm(field.getKey().substring(1));

        value(entityAnnot, field.getValue(), codec);
        if (annotatable != null) {
          annotatable.getAnnotations().add(entityAnnot);
        }
      } else if (type == null && field.getKey().endsWith(getJSONAnnotation(Constants.JSON_TYPE))) {
        type = field.getValue().asText();
      } else if (field.getKey().endsWith(getJSONAnnotation(Constants.JSON_COUNT))) {
        final Property property = new Property();
        property.setName(field.getKey());
        property.setValue(ValueType.PRIMITIVE, Integer.parseInt(field.getValue().asText()));
        properties.add(property);
      } else if (annotation == null && customAnnotation.matches() && !"odata".equals(customAnnotation.group(2))) {
        annotation = new Annotation();
        annotation.setTerm(customAnnotation.group(2) + "." + customAnnotation.group(3));
        value(annotation, field.getValue(), codec);
      } else {
        final Property property = new Property();
        property.setName(field.getKey());
        property.setType(type == null
            ? null
                : new EdmTypeInfo.Builder().setTypeExpression(type).build().internal());
        type = null;

        value(property, field.getValue(), codec);
        properties.add(property);

        if (annotation != null) {
          property.getAnnotations().add(annotation);
          annotation = null;
        }
      }
    }
  }

  private Object fromPrimitive(final JsonNode node, final EdmTypeInfo typeInfo) throws EdmPrimitiveTypeException {
    return node.isNull() ? null
        : typeInfo == null ? node.asText()
            : typeInfo.getPrimitiveTypeKind().isGeospatial()
            ? getGeoDeserializer().deserialize(node, typeInfo)
                : node.isBigDecimal()
                ?((EdmPrimitiveType) typeInfo.getType())
                    .valueOfString(node.asText(), true, null,
                           node.decimalValue().precision(), node.decimalValue().scale(), true,
                           ((EdmPrimitiveType) typeInfo.getType()).getDefaultType())
                 :((EdmPrimitiveType) typeInfo.getType())
                    .valueOfString(node.asText(), true, null,
                           Constants.DEFAULT_PRECISION, Constants.DEFAULT_SCALE, true,
                           ((EdmPrimitiveType) typeInfo.getType()).getDefaultType());
  }

  private Object fromComplex(final ObjectNode node, final ObjectCodec codec)
      throws IOException, EdmPrimitiveTypeException {

    final ComplexValue complexValue = new ComplexValue();
    final Set<String> toRemove = new HashSet<>();
    for (final Iterator<Map.Entry<String, JsonNode>> itor = node.properties().iterator(); itor.hasNext();) {
      final Map.Entry<String, JsonNode> field = itor.next();

      links(field, complexValue, toRemove, node, codec);
    }
    node.remove(toRemove);

    populate(complexValue, complexValue.getValue(), node, codec);
    return complexValue;
  }

  /**
   * Decides whether a container-node member of a collection is a GeoJSON geometry object rather than a
   * complex value, and returns the geospatial type to read it as, or {@code null} when it is not one.
   *
   * <p>A member of a {@code Collection(Edm.Geometry*)}/{@code Collection(Edm.Geography*)} property is
   * written as a bare GeoJSON object ([OData-JSON] section 7.1), exactly like a single-valued geo
   * property, so it must be read by the geo deserializer and not by {@code fromComplex}. The element
   * type is authoritative when the payload declares one; without a declared type the member is only
   * treated as geospatial when it actually looks like a GeoJSON geometry - a {@code "type"} member,
   * no {@code @odata.type}, and either {@code "coordinates"} or {@code "geometries"} - so a complex
   * value that merely happens to carry a property called {@code type} is left alone. The guessed
   * dimension is the same {@code Edm.Geography*} the single-valued path guesses, because a payload
   * without a declared type does not say which dimension it is.
   *
   * @param elementType the collection's element type, or {@code null} when the payload declares none
   * @param child the collection member being read
   * @return the geospatial type to read the member as, or {@code null} when it is not geospatial
   */
  private EdmTypeInfo geospatialElementType(final EdmTypeInfo elementType, final JsonNode child) {
    if (elementType != null) {
      return elementType.isPrimitiveType() && elementType.getPrimitiveTypeKind().isGeospatial()
          ? elementType : null;
    }
    return child.has(Constants.ATTR_TYPE) && !child.has(Constants.JSON_TYPE)
        && (child.has(Constants.JSON_COORDINATES) || child.has(Constants.JSON_GEOMETRIES))
        ? new EdmTypeInfo.Builder()
            .setTypeExpression("Edm.Geography" + child.get(Constants.ATTR_TYPE).asText()).build()
        : null;
  }

  private void fromCollection(final Valuable valuable, final Iterator<JsonNode> nodeItor, final EdmTypeInfo typeInfo,
      final ObjectCodec codec) throws IOException, EdmPrimitiveTypeException {

    final List<Object> values = new ArrayList<>();
    ValueType valueType = ValueType.COLLECTION_PRIMITIVE;

    final EdmTypeInfo type = typeInfo == null ? null
        : new EdmTypeInfo.Builder().setTypeExpression(typeInfo.getFullQualifiedName().toString()).build();

    while (nodeItor.hasNext()) {
      final JsonNode child = nodeItor.next();

      if (child.isValueNode()) {
        if (typeInfo == null || typeInfo.isPrimitiveType()) {
          final Object value = fromPrimitive(child, type);
          valueType = value instanceof Geospatial ? ValueType.COLLECTION_GEOSPATIAL : ValueType.COLLECTION_PRIMITIVE;
          values.add(value);
        } else {
          valueType = ValueType.COLLECTION_ENUM;
          values.add(child.asText());
        }
      } else if (child.isContainerNode()) {
        final EdmTypeInfo geoElementType = geospatialElementType(type, child);
        if (geoElementType != null) {
          valueType = ValueType.COLLECTION_GEOSPATIAL;
          values.add(getGeoDeserializer().deserialize(child, geoElementType));
          continue;
        }
        EdmTypeInfo childType = null;
        if (child.has(Constants.JSON_TYPE) && child instanceof ObjectNode childObjNode) {
          String typeName = child.get(Constants.JSON_TYPE).asText();
          childType = typeName == null ? null
              : new EdmTypeInfo.Builder().setTypeExpression(typeName).build();
          childObjNode.remove(Constants.JSON_TYPE);
        }
        final Object value = child instanceof ObjectNode childObj ? fromComplex(childObj, codec) : null;
        if (childType != null && value instanceof ComplexValue cv) {
          cv.setTypeName(childType.external());
        }
        valueType = ValueType.COLLECTION_COMPLEX;
        values.add(value);
      }
    }
    valuable.setValue(valueType, values);
  }

  protected void value(final Valuable valuable, final JsonNode node, final ObjectCodec codec)
      throws IOException, EdmPrimitiveTypeException {

    EdmTypeInfo typeInfo = (valuable.getType() == null || valuable.getType().isBlank()) ? null
        : new EdmTypeInfo.Builder().setTypeExpression(valuable.getType()).build();

    final Map.Entry<PropertyType, EdmTypeInfo> guessed = guessPropertyType(node);
    if (typeInfo == null) {
      typeInfo = guessed.getValue();
    }

    final PropertyType propType = typeInfo == null ? guessed.getKey()
        : typeInfo.isCollection() ? PropertyType.COLLECTION
            : typeInfo.isPrimitiveType() ? PropertyType.PRIMITIVE
                : node.isValueNode() ? PropertyType.ENUM : PropertyType.COMPLEX;

    switch (propType) {
    case COLLECTION:
      fromCollection(valuable, node.elements(), typeInfo, codec);
      break;

    case COMPLEX:
      if (node.has(Constants.JSON_TYPE) && node instanceof ObjectNode objNode0) {
        valuable.setType(node.get(Constants.JSON_TYPE).asText());
        objNode0.remove(Constants.JSON_TYPE);
      }
      final Object value = node instanceof ObjectNode objNode1 ? fromComplex(objNode1, codec) : null;
      if (value instanceof ComplexValue complexVal) {
        complexVal.setTypeName(valuable.getType());
      }
      valuable.setValue(ValueType.COMPLEX, value);
      break;

    case ENUM:
      if(!node.isNull()) {
    	  valuable.setValue(ValueType.ENUM, node.asText());
      }
      break;

    case PRIMITIVE:
      if (valuable.getType() == null && typeInfo != null) {
        valuable.setType(typeInfo.getFullQualifiedName().toString());
      }
      final Object primitiveValue = fromPrimitive(node, typeInfo);
      valuable.setValue(primitiveValue instanceof Geospatial ? ValueType.GEOSPATIAL : ValueType.PRIMITIVE,
          primitiveValue);
      break;

    case EMPTY:
    default:
      valuable.setValue(ValueType.PRIMITIVE, "");
    }
  }

  @Override
  public ResWrap<EntityCollection> toEntitySet(final InputStream input) throws ODataDeserializerException {
    try {
      parser = createParser(input);
      return new JsonEntitySetDeserializer(serverMode).doDeserialize(parser);
    } catch (final IOException e) {
      throw new ODataDeserializerException(e);
    }
  }

  @Override
  public ResWrap<Entity> toEntity(final InputStream input) throws ODataDeserializerException {
    try {
      parser = createParser(input);
      return new JsonEntityDeserializer(serverMode).doDeserialize(parser);
    } catch (final IOException e) {
      throw new ODataDeserializerException(e);
    }
  }

  @Override
  public ResWrap<Property> toProperty(final InputStream input) throws ODataDeserializerException {
    try {
      parser = createParser(input);
      return new JsonPropertyDeserializer(serverMode).doDeserialize(parser);
    } catch (final IOException e) {
      throw new ODataDeserializerException(e);
    }
  }

  @Override
  public ODataError toError(final InputStream input) throws ODataDeserializerException {
    try {
      parser = createParser(input);
      return new JsonODataErrorDeserializer(serverMode).doDeserialize(parser);
    } catch (final IOException e) {
      throw new ODataDeserializerException(e);
    }
  }
}
