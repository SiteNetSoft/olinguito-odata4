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
 * Copyright 2026 SiteNetSoft - Converted switch statements to switch expressions
 * Copyright 2026 SiteNetSoft - Permit GET on dynamic (open-type) property path segments
 * Copyright 2026 SiteNetSoft - OpenType CRUD Task 2: document that PUT/PATCH/DELETE on dynamic
 * property path segments bypass the EDM property nullability/collection checks
 * Copyright 2026 SiteNetSoft - Tier 5 Wave 2 Task 1: $schemaversion (OData 4.01 section 11.2.12)
 * MAY be included in any request, so column 13 is true in every row, including batch and
 * mediaStream which are otherwise all-false
 * Copyright 2026 SiteNetSoft - Tier 5 Wave 2 Task 3: $schemaversion is exempt from the
 * method-specific query-option checks, so it may also accompany non-read requests such as $batch
 * Copyright 2026 SiteNetSoft - Tier 8 Wave 4: allow $compute wherever $select is allowed
 * Copyright 2026 SiteNetSoft - parser review: a PUT, PATCH or POST may carry $select and $expand only, every
 *   option counts (not only the last one)
 */
package org.sitenetsoft.olinguito.server.core.uri.validator;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.sitenetsoft.olinguito.commons.api.edm.EdmFunction;
import org.sitenetsoft.olinguito.commons.api.edm.EdmProperty;
import org.sitenetsoft.olinguito.commons.api.edm.EdmReturnType;
import org.sitenetsoft.olinguito.commons.api.edm.EdmType;
import org.sitenetsoft.olinguito.commons.api.edm.constants.EdmTypeKind;
import org.sitenetsoft.olinguito.commons.api.http.HttpMethod;
import org.sitenetsoft.olinguito.server.api.uri.UriInfo;
import org.sitenetsoft.olinguito.server.api.uri.UriResource;
import org.sitenetsoft.olinguito.server.api.uri.UriResourceAction;
import org.sitenetsoft.olinguito.server.api.uri.UriResourceFunction;
import org.sitenetsoft.olinguito.server.api.uri.UriResourceKind;
import org.sitenetsoft.olinguito.server.api.uri.UriResourcePartTyped;
import org.sitenetsoft.olinguito.server.api.uri.UriResourceProperty;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.SystemQueryOption;
import org.sitenetsoft.olinguito.server.api.uri.queryoption.SystemQueryOptionKind;

public class UriValidator {

  //@formatter:off (Eclipse formatter)
  //CHECKSTYLE:OFF (Maven checkstyle)
  // Column indices:
  // 0-FILTER  1-FORMAT  2-EXPAND  3-ID  4-COUNT  5-ORDERBY
  // 6-SEARCH  7-SELECT (and COMPUTE)  8-SKIP  9-SKIPTOKEN  10-TOP  11-APPLY  12-DELTATOKEN
  // 13-SCHEMAVERSION
  private static final boolean[][] decisionMatrix = {
    // all                          0
    {true,  true,  true,  false, true,  true,  true,  true,  true,  true,  true,  true,  true,  true},
    // batch                        1
    {false, false, false, false, false, false, false, false, false, false, false, false, false, true},
    // crossjoin                    2
    {true,  true,  true,  false, true,  true,  true,  true,  true,  true,  true,  true,  true,  true},
    // entityId                     3
    {false, true,  true,  true,  false, false, false, true,  false, false, false, false, false, true},
    // metadata                     4
    {false, true,  false, false, false, false, false, false, false, false, false, false, false, true},
    // service                      5
    {false, true,  false, false, false, false, false, false, false, false, false, false, false, true},
    // entitySet                    6
    {true,  true,  true,  false, true,  true,  true,  true,  true,  true,  true,  true,  true,  true},
    // entitySetCount               7
    {true,  false, false, false, false, false, true,  false, false, false, false, true,  true,  true},
    // entity                       8
    {false, true,  true,  false, false, false, false, true,  false, false, false, false, false, true},
    // mediaStream                  9
    {false, false, false, false, false, false, false, false, false, false, false, false, false, true},
    // references                  10
    {true,  true,  false, false, true,  true,  true,  false, true,  true,  true,  false, true,  true},
    // reference                   11
    {false, true,  false, false, false, false, false, false, false, false, false, false, false, true},
    // propertyComplex             12
    {false, true,  true,  false, false, false, false, true,  false, false, false, false, false, true},
    // propertyComplexCollection   13
    {true,  true,  true,  false, true,  true,  false, true,  true,  true,  true,  true,  true,  true},
    // propComplexCollectionCount  14
    {true,  false, false, false, false, false, false, false, false, false, false, true,  false, true},
    // propertyPrimitive           15
    {false, true,  false, false, false, false, false, false, false, false, false, false, false, true},
    // propPrimitiveCollection     16
    {true,  true,  false, false, true,  true,  false, false, true,  true,  true,  false, true,  true},
    // propPrimitiveCollCount      17
    {true,  false, false, false, false, false, false, false, false, false, false, false, false, true},
    // propertyPrimitiveValue      18
    {false, true,  false, false, false, false, false, false, false, false, false, false, false, true},
    // none                        19
    {false, true,  false, false, false, false, false, false, false, false, false, false, false, true}
  };
  //CHECKSTYLE:ON
  //@formatter:on

  private enum UriType {
    all(0),
    batch(1),
    crossjoin(2),
    entityId(3),
    metadata(4),
    service(5),
    entitySet(6),
    entitySetCount(7),
    entity(8),
    mediaStream(9),
    references(10),
    reference(11),
    propertyComplex(12),
    propertyComplexCollection(13),
    propertyComplexCollectionCount(14),
    propertyPrimitive(15),
    propertyPrimitiveCollection(16),
    propertyPrimitiveCollectionCount(17),
    propertyPrimitiveValue(18),
    none(19);

    private final int idx;

    UriType(final int i) {
      idx = i;
    }

    public int getIndex() {
      return idx;
    }
  }

  private static final Map<SystemQueryOptionKind, Integer> OPTION_INDEX;
  static {
    Map<SystemQueryOptionKind, Integer> temp =
        new EnumMap<>(SystemQueryOptionKind.class);
    temp.put(SystemQueryOptionKind.FILTER, 0);
    temp.put(SystemQueryOptionKind.FORMAT, 1);
    temp.put(SystemQueryOptionKind.EXPAND, 2);
    temp.put(SystemQueryOptionKind.ID, 3);
    temp.put(SystemQueryOptionKind.COUNT, 4);
    temp.put(SystemQueryOptionKind.ORDERBY, 5);
    temp.put(SystemQueryOptionKind.SEARCH, 6);
    temp.put(SystemQueryOptionKind.SELECT, 7);
    temp.put(SystemQueryOptionKind.SKIP, 8);
    temp.put(SystemQueryOptionKind.SKIPTOKEN, 9);
    temp.put(SystemQueryOptionKind.TOP, 10);
    temp.put(SystemQueryOptionKind.APPLY, 11);
    temp.put(SystemQueryOptionKind.DELTATOKEN, 12);
    temp.put(SystemQueryOptionKind.SCHEMAVERSION, 13);
    // $compute shares the $select column deliberately. [OData-URL] 5.1 groups the three together --
    // "Resource paths identifying a single entity, a complex type instance, a collection of
    // entities, or a collection of complex type instances allow $compute, $expand and $select" --
    // so it is allowed in exactly the places $select is, including being disallowed on /$count.
    temp.put(SystemQueryOptionKind.COMPUTE, 7);
    OPTION_INDEX = Collections.unmodifiableMap(temp);
  }

  public void validate(final UriInfo uriInfo, final HttpMethod httpMethod) throws UriValidationException {
    final UriType uriType = getUriType(uriInfo);
    if (HttpMethod.GET == httpMethod) {
      validateReadQueryOptions(uriType, uriInfo.getSystemQueryOptions());
    } else {
      validateNonReadQueryOptions(uriType, isAction(uriInfo), uriInfo.getSystemQueryOptions(), httpMethod);
      validatePropertyOperations(uriInfo, httpMethod);
    }
  }

  private UriType getUriType(final UriInfo uriInfo) throws UriValidationException {
    return switch (uriInfo.getKind()) {
      case all -> UriType.all;
      case batch -> UriType.batch;
      case crossjoin -> UriType.crossjoin;
      case entityId -> UriType.entityId;
      case metadata -> UriType.metadata;
      case resource -> getUriTypeForResource(uriInfo.getUriResourceParts());
      case service -> UriType.service;
    };
  }

  /**
   * Determines the URI type for a resource path.
   * The URI parser has already made sure that there are enough segments for a given type of the last segment,
   * but don't try to extract always the second-to-last segment, it could cause an {@link IndexOutOfBoundsException}.
   */
  private UriType getUriTypeForResource(final List<UriResource> segments) throws UriValidationException {
    final UriResource lastPathSegment = segments.get(segments.size() - 1);

    return switch (lastPathSegment.getKind()) {
      case count -> getUriTypeForCount(segments.get(segments.size() - 2));
      case action -> getUriTypeForAction(lastPathSegment);
      case complexProperty -> getUriTypeForComplexProperty(lastPathSegment);
      case dynamicProperty -> UriType.propertyPrimitive;
      case entitySet, navigationProperty -> getUriTypeForEntitySet(lastPathSegment);
      case function -> getUriTypeForFunction(lastPathSegment);
      case primitiveProperty -> getUriTypeForPrimitiveProperty(lastPathSegment);
      case ref -> getUriTypeForRef(segments.get(segments.size() - 2));
      case singleton -> UriType.entity;
      case value -> getUriTypeForValue(segments.get(segments.size() - 2));
      default -> throw new UriValidationException("Unsupported uriResource kind: " + lastPathSegment.getKind(),
          UriValidationException.MessageKeys.UNSUPPORTED_URI_RESOURCE_KIND, lastPathSegment.getKind().toString());
    };
  }

  private UriType getUriTypeForValue(final UriResource secondLastPathSegment) throws UriValidationException {
    return switch (secondLastPathSegment.getKind()) {
      case primitiveProperty -> UriType.propertyPrimitiveValue;
      case entitySet, navigationProperty, singleton -> UriType.mediaStream;
      case function -> {
        UriResourceFunction uriFunction = (UriResourceFunction) secondLastPathSegment;
        final EdmFunction function = uriFunction.getFunction();
        yield function.getReturnType().getType().getKind() == EdmTypeKind.ENTITY ?
            UriType.mediaStream : UriType.propertyPrimitiveValue;
      }
      default -> throw new UriValidationException(
          "Unexpected kind in path segment before $value: " + secondLastPathSegment.getKind(),
          UriValidationException.MessageKeys.UNALLOWED_KIND_BEFORE_VALUE, secondLastPathSegment.toString());
    };
  }

  private UriType getUriTypeForRef(final UriResource secondLastPathSegment) throws UriValidationException {
    return isCollection(secondLastPathSegment) ? UriType.references : UriType.reference;
  }

  private boolean isCollection(final UriResource pathSegment) throws UriValidationException {
    if (pathSegment instanceof UriResourcePartTyped partTyped) {
      return partTyped.isCollection();
    } else {
      throw new UriValidationException(
          "Path segment is not an instance of UriResourcePartTyped but " + pathSegment.getClass(),
          UriValidationException.MessageKeys.LAST_SEGMENT_NOT_TYPED, pathSegment.toString());
    }
  }

  private UriType getUriTypeForPrimitiveProperty(final UriResource lastPathSegment) throws UriValidationException {
    return isCollection(lastPathSegment) ? UriType.propertyPrimitiveCollection : UriType.propertyPrimitive;
  }

  private UriType getUriTypeForFunction(final UriResource lastPathSegment) throws UriValidationException {
    final UriResourceFunction uriFunction = (UriResourceFunction) lastPathSegment;
    final boolean isCollection = uriFunction.isCollection();
    final EdmTypeKind typeKind = uriFunction.getFunction().getReturnType().getType().getKind();
    return switch (typeKind) {
      case ENTITY -> isCollection ? UriType.entitySet : UriType.entity;
      case PRIMITIVE, ENUM, DEFINITION ->
          isCollection ? UriType.propertyPrimitiveCollection : UriType.propertyPrimitive;
      case COMPLEX -> isCollection ? UriType.propertyComplexCollection : UriType.propertyComplex;
      default -> throw new UriValidationException(
          "Unsupported function return type: " + typeKind,
          UriValidationException.MessageKeys.UNSUPPORTED_FUNCTION_RETURN_TYPE, typeKind.toString());
    };
  }

  private UriType getUriTypeForEntitySet(final UriResource lastPathSegment) throws UriValidationException {
    return isCollection(lastPathSegment) ? UriType.entitySet : UriType.entity;
  }

  private UriType getUriTypeForComplexProperty(final UriResource lastPathSegment) throws UriValidationException {
    return isCollection(lastPathSegment) ? UriType.propertyComplexCollection : UriType.propertyComplex;
  }

  private UriType getUriTypeForAction(final UriResource lastPathSegment) throws UriValidationException {
    final EdmReturnType rt = ((UriResourceAction) lastPathSegment).getAction().getReturnType();
    if (rt == null) {
      return UriType.none;
    }
    return switch (rt.getType().getKind()) {
      case ENTITY -> rt.isCollection() ? UriType.entitySet : UriType.entity;
      case PRIMITIVE, ENUM, DEFINITION ->
          rt.isCollection() ? UriType.propertyPrimitiveCollection : UriType.propertyPrimitive;
      case COMPLEX -> rt.isCollection() ? UriType.propertyComplexCollection : UriType.propertyComplex;
      default -> throw new UriValidationException(
          "Unsupported action return type: " + rt.getType().getKind(),
          UriValidationException.MessageKeys.UNSUPPORTED_ACTION_RETURN_TYPE,
          rt.getType().getKind().toString());
    };
  }

  private UriType getUriTypeForCount(final UriResource secondLastPathSegment) throws UriValidationException {
    return switch (secondLastPathSegment.getKind()) {
      case entitySet, navigationProperty -> UriType.entitySetCount;
      case complexProperty -> UriType.propertyComplexCollectionCount;
      case primitiveProperty -> UriType.propertyPrimitiveCollectionCount;
      case function -> {
        final UriResourceFunction uriFunction = (UriResourceFunction) secondLastPathSegment;
        final EdmFunction function = uriFunction.getFunction();
        final EdmType returnType = function.getReturnType().getType();
        yield switch (returnType.getKind()) {
          case ENTITY -> UriType.entitySetCount;
          case COMPLEX -> UriType.propertyComplexCollectionCount;
          case PRIMITIVE, ENUM, DEFINITION -> UriType.propertyPrimitiveCollectionCount;
          default -> throw new UriValidationException(
              "Unsupported return type: " + returnType.getKind(),
              UriValidationException.MessageKeys.UNSUPPORTED_FUNCTION_RETURN_TYPE,
              returnType.getKind().toString());
        };
      }
      default -> throw new UriValidationException(
          "Illegal path part kind before $count: " + secondLastPathSegment.getKind(),
          UriValidationException.MessageKeys.UNALLOWED_KIND_BEFORE_COUNT,
          secondLastPathSegment.toString());
    };
  }

  private void validateReadQueryOptions(final UriType uriType, final List<SystemQueryOption> options)
      throws UriValidationException {
    for (final SystemQueryOption option : options) {
      final SystemQueryOptionKind kind = option.getKind();
      if (OPTION_INDEX.containsKey(kind)) {
        final int columnIndex = OPTION_INDEX.get(kind);
        if (!decisionMatrix[uriType.getIndex()][columnIndex]) {
          throw new UriValidationException("System query option not allowed: " + option.getName(),
              UriValidationException.MessageKeys.SYSTEM_QUERY_OPTION_NOT_ALLOWED, option.getName());
        }
      } else {
        throw new UriValidationException("Unsupported option: " + kind,
            UriValidationException.MessageKeys.UNSUPPORTED_QUERY_OPTION, kind.toString());
      }
    }
  }

  /**
   * Validates the system query options of a request that is not a read request.
   *
   * @param uriType the URI type of the request
   * @param isAction whether the last path segment is an action
   * @param allOptions the system query options of the request, <code>$schemaversion</code> included
   * @param httpMethod the HTTP method of the request
   * @throws UriValidationException if an option is not allowed for this method and URI type
   */
  private void validateNonReadQueryOptions(final UriType uriType, final boolean isAction,
      final List<SystemQueryOption> allOptions, final HttpMethod httpMethod) throws UriValidationException {
    // OData 4.01, Part 1: Protocol, section 11.2.12: $schemaversion MAY be included in any request,
    // whatever its HTTP method, so it never takes part in the method-specific checks below. Without
    // this exemption a POST $batch?$schemaversion=... would be rejected as a bad request and the
    // batch-part inheritance of the option could never be reached.
    final List<SystemQueryOption> options = allOptions.stream()
        .filter(option -> SystemQueryOptionKind.SCHEMAVERSION != option.getKind())
        .toList();

    if (httpMethod == HttpMethod.POST && isAction) {
      // From the OData specification:
      // For POST requests to an action URL the return type of the action determines the applicable
      // system query options that a service MAY support, following the same rules as GET requests.
      validateReadQueryOptions(uriType, options);

    } else if (httpMethod == HttpMethod.DELETE && uriType == UriType.references) {
      // Only $id is allowed as SystemQueryOption for DELETE on a reference collection.
      for (final SystemQueryOption option : options) {
        if (SystemQueryOptionKind.ID != option.getKind()) {
          throw new UriValidationException(
              "System query option " + option.getName() + " is not allowed for method " + httpMethod,
              UriValidationException.MessageKeys.SYSTEM_QUERY_OPTION_NOT_ALLOWED_FOR_HTTP_METHOD,
              option.getName(), httpMethod.toString());
        }
      }

    } else if (!options.isEmpty() && !checkIfSelectOrExpand(options, httpMethod)) {
      StringBuilder optionsString = new StringBuilder();
      for (final SystemQueryOption option : options) {
        optionsString.append(option.getName()).append(' ');
      }
      throw new UriValidationException(
          "System query option(s) " + optionsString.toString() + "not allowed for method " + httpMethod,
          UriValidationException.MessageKeys.SYSTEM_QUERY_OPTION_NOT_ALLOWED_FOR_HTTP_METHOD,
          optionsString.toString(), httpMethod.toString());
    }
  }

  /**
   * Whether every option is $select or $expand on a PUT, PATCH or POST request, the only options such a
   * request may carry (they shape its response). Every option counts: before, only the last one decided,
   * so "$filter=...&amp;$select=..." passed.
   */
  private boolean checkIfSelectOrExpand(List<SystemQueryOption> options, HttpMethod httpMethod) {
    if (httpMethod != HttpMethod.PUT && httpMethod != HttpMethod.PATCH && httpMethod != HttpMethod.POST) {
      return false;
    }
    for (final SystemQueryOption queryOption : options) {
      if (queryOption.getKind() != SystemQueryOptionKind.EXPAND
          && queryOption.getKind() != SystemQueryOptionKind.SELECT) {
        return false;
      }
    }
    return true;
  }

private boolean isAction(final UriInfo uriInfo) {
    List<UriResource> uriResourceParts = uriInfo.getUriResourceParts();
    return !uriResourceParts.isEmpty()
        && UriResourceKind.action == uriResourceParts.get(uriResourceParts.size() - 1).getKind();
  }

  private void validatePropertyOperations(final UriInfo uriInfo, final HttpMethod method)
      throws UriValidationException {
    final List<UriResource> parts = uriInfo.getUriResourceParts();
    final UriResource last = !parts.isEmpty() ? parts.get(parts.size() - 1) : null;
    final UriResource previous = parts.size() > 1 ? parts.get(parts.size() - 2) : null;
    // Deliberately excludes UriResourceKind.dynamicProperty: a dynamic (open-type) property has no
    // EDM declaration to dereference (no EdmProperty, so no isCollection()/isNullable() to check),
    // and is conceptually always writable/removable. Only declared primitiveProperty/complexProperty
    // segments (and $value directly after a primitiveProperty) reach the EdmProperty dereference
    // below; PUT/PATCH/DELETE on a dynamic-property last segment fall straight through unrestricted.
    if (last != null
        && (last.getKind() == UriResourceKind.primitiveProperty
        || last.getKind() == UriResourceKind.complexProperty
        || (last.getKind() == UriResourceKind.value
            && previous != null && previous.getKind() == UriResourceKind.primitiveProperty))) {
      final EdmProperty property = ((UriResourceProperty)
          (last.getKind() == UriResourceKind.value ? previous : last)).getProperty();
      if (method == HttpMethod.PATCH && property.isCollection()) {
        throw new UriValidationException("Attempt to patch collection property.",
            UriValidationException.MessageKeys.UNSUPPORTED_HTTP_METHOD, method.toString());
      }
      if (method == HttpMethod.DELETE && !property.isNullable()) {
        throw new UriValidationException("Attempt to delete non-nullable property.",
            UriValidationException.MessageKeys.UNSUPPORTED_HTTP_METHOD, method.toString());
      }
    }
  }
}
