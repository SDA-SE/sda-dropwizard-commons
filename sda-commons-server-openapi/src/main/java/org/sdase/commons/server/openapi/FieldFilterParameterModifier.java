package org.sdase.commons.server.openapi;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.sdase.commons.server.jackson.EnableFieldFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class FieldFilterParameterModifier {

  private static final Logger LOGGER = LoggerFactory.getLogger(FieldFilterParameterModifier.class);
  private static final String PARAMETER_REF_PREFIX = "#/components/parameters/";

  private FieldFilterParameterModifier() {}

  static void addParameter(OpenAPI openApi, PathItem path, Operation operation, Method method) {
    if (!hasFilterableJsonResponse(operation, method)) {
      return;
    }

    boolean unresolved = false;
    for (Parameter parameter :
        Stream.concat(parameters(path.getParameters()), parameters(operation.getParameters()))
            .toList()) {
      Parameter resolved = resolveParameter(openApi, parameter, new HashSet<>());
      if (resolved == null) {
        unresolved = true;
      } else if ("query".equals(resolved.getIn()) && "fields".equals(resolved.getName())) {
        return;
      }
    }
    if (unresolved) {
      LOGGER.warn(
          "Cannot safely add the fields query parameter to operation '{}' because a parameter"
              + " reference could not be resolved.",
          operation.getOperationId());
      return;
    }

    operation.addParametersItem(
        new QueryParameter()
            .name("fields")
            .description("Select response fields using comma-separated field names.")
            .required(false)
            .schema(new StringSchema()));
  }

  private static Stream<Parameter> parameters(List<Parameter> parameters) {
    return parameters == null ? Stream.empty() : parameters.stream();
  }

  private static Parameter resolveParameter(
      OpenAPI openApi, Parameter parameter, Set<String> seen) {
    if (parameter == null) {
      return null;
    }
    String ref = parameter.get$ref();
    if (ref == null) {
      return parameter;
    }
    if (!ref.startsWith(PARAMETER_REF_PREFIX)
        || !seen.add(ref)
        || openApi.getComponents() == null
        || openApi.getComponents().getParameters() == null) {
      return null;
    }
    String name =
        ref.substring(PARAMETER_REF_PREFIX.length()).replace("~1", "/").replace("~0", "~");
    return resolveParameter(openApi, openApi.getComponents().getParameters().get(name), seen);
  }

  private static boolean hasFilterableJsonResponse(Operation result, Method method) {
    io.swagger.v3.oas.annotations.Operation operation =
        method.getAnnotation(io.swagger.v3.oas.annotations.Operation.class);
    Stream<ApiResponse> operationResponses =
        operation == null ? Stream.empty() : Arrays.stream(operation.responses());
    Stream<Type> documentedTypes =
        Stream.concat(
                Arrays.stream(method.getAnnotationsByType(ApiResponse.class)), operationResponses)
            .filter(
                response ->
                    response.responseCode().startsWith("2")
                        || response.responseCode().equals("default"))
            .flatMap(response -> Arrays.stream(response.content()))
            .flatMap(
                content ->
                    Arrays.stream(
                        new Class<?>[] {
                          content.schema().implementation(),
                          content.array().schema().implementation()
                        }))
            .filter(type -> type != Void.class)
            .map(type -> (Type) type);
    Set<String> filterableRefs =
        Stream.concat(Stream.of(method.getGenericReturnType()), documentedTypes)
            .flatMap(FieldFilterParameterModifier::filterableTypes)
            .map(
                type ->
                    ModelConverters.getInstance()
                        .resolveAsResolvedSchema(new AnnotatedType(type).resolveAsRef(true))
                        .schema)
            .filter(schema -> schema != null && schema.get$ref() != null)
            .map(Schema::get$ref)
            .collect(java.util.stream.Collectors.toSet());
    return !filterableRefs.isEmpty()
        && result.getResponses() != null
        && result.getResponses().entrySet().stream()
            .filter(entry -> entry.getKey().startsWith("2") || entry.getKey().equals("default"))
            .map(entry -> entry.getValue().getContent())
            .filter(content -> content != null)
            .flatMap(
                content ->
                    Stream.of(content.get("application/json"), content.get("*/*"))
                        .filter(mediaType -> mediaType != null))
            .anyMatch(mediaType -> containsFilterableSchema(mediaType.getSchema(), filterableRefs));
  }

  private static Stream<Class<?>> filterableTypes(Type type) {
    if (type instanceof Class<?> clazz) {
      if (clazz.isArray()) {
        return filterableTypes(clazz.getComponentType());
      }
      return clazz.isAnnotationPresent(EnableFieldFilter.class) ? Stream.of(clazz) : Stream.empty();
    }
    if (type instanceof ParameterizedType parameterizedType) {
      return Arrays.stream(parameterizedType.getActualTypeArguments())
          .flatMap(FieldFilterParameterModifier::filterableTypes);
    }
    return Stream.empty();
  }

  private static boolean containsFilterableSchema(Schema<?> schema, Set<String> filterableRefs) {
    if (schema == null) {
      return false;
    }
    return filterableRefs.contains(schema.get$ref())
        || containsFilterableSchema(schema.getItems(), filterableRefs);
  }
}
