package org.sdase.commons.server.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.jaxrs2.Reader;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.sdase.commons.server.openapi.apps.fieldfilter.FieldFilterApi;

class FieldFilterOpenApiExtensionTest {

  @Test
  void shouldNotDocumentFieldsWithoutOptIn() throws Exception {
    // given
    var bundle = OpenApiBundle.builder().addResourcePackageClass(FieldFilterApi.class).build();

    // when
    OpenAPI api = Json.mapper().readValue(bundle.generateOpenApiAsJson(), OpenAPI.class);

    // then
    assertThat(api.getPaths().get("/field-filter/searches").getPost().getParameters())
        .isNullOrEmpty();
  }

  @Test
  void shouldNotModifyOtherSwaggerReaders() {
    // when
    OpenAPI api = new Reader().read(Set.of(FieldFilterApi.class));

    // then
    assertThat(api.getPaths().get("/field-filter/searches").getPost().getParameters())
        .isNullOrEmpty();
  }

  @Test
  void shouldDocumentFieldsForAnnotatedResponse() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertFields(api.getPaths().get("/field-filter/searches").getPost());
  }

  @Test
  void shouldDocumentFieldsForExplicitResponseSchema() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertFields(api.getPaths().get("/field-filter/response").getGet());
  }

  @Test
  void shouldDocumentFieldsForListOfAnnotatedResources() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertFields(api.getPaths().get("/field-filter/list").getGet());
  }

  @Test
  void shouldNotDocumentFieldsForNonJsonResponses() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertThat(api.getPaths().get("/field-filter/text").getGet().getParameters()).isNullOrEmpty();
  }

  @Test
  void shouldNotDocumentFieldsForUnfilteredResponses() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertThat(api.getPaths().get("/field-filter/unfiltered").getGet().getParameters())
        .isNullOrEmpty();
  }

  @Test
  void shouldUseExplicitResponseSchemaInsteadOfReturnType() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertThat(api.getPaths().get("/field-filter/different-schema").getGet().getParameters())
        .isNullOrEmpty();
  }

  @Test
  void shouldNotMixTypesFromDifferentResponseMedia() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertThat(api.getPaths().get("/field-filter/mixed-responses").getGet().getParameters())
        .isNullOrEmpty();
  }

  @Test
  void shouldKeepExplicitFieldsParameter() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertThat(api.getPaths().get("/field-filter/explicit").getGet().getParameters())
        .singleElement()
        .satisfies(
            parameter -> {
              assertThat(parameter.getName()).isEqualTo("fields");
              assertThat(parameter.getIn()).isEqualTo("query");
              assertThat(parameter.getDescription()).isEqualTo("Existing documentation");
            });
  }

  @Test
  void shouldNotAddFieldsWhenAParameterReferenceCannotBeResolved() throws Exception {
    // given
    OpenAPI api = generateOpenApi();

    // when / then
    assertThat(api.getPaths().get("/field-filter/reference").getGet().getParameters())
        .singleElement()
        .satisfies(
            parameter ->
                assertThat(parameter.get$ref())
                    .isEqualTo("#/components/parameters/SelectedFields"));
  }

  @Test
  void shouldPreservePathLevelReferencedFields() throws Exception {
    // given
    OpenAPI api = generateOpenApi();
    Operation operation = api.getPaths().get("/field-filter/searches").getPost();
    operation.setParameters(null);
    api.setComponents(
        new Components().addParameters("SelectedFields", new QueryParameter().name("fields")));
    PathItem path =
        new PathItem()
            .parameters(List.of(new Parameter().$ref("#/components/parameters/SelectedFields")));

    // when
    FieldFilterParameterModifier.addParameter(
        api, path, operation, FieldFilterApi.class.getMethod("search"));

    // then
    assertThat(operation.getParameters()).isNullOrEmpty();
    assertThat(path.getParameters())
        .singleElement()
        .extracting(Parameter::get$ref)
        .isEqualTo("#/components/parameters/SelectedFields");
  }

  @Test
  void shouldAddFieldsAlongsideAnUnrelatedReferencedParameter() throws Exception {
    // given
    OpenAPI api = generateOpenApi();
    Operation operation = api.getPaths().get("/field-filter/searches").getPost();
    operation.setParameters(
        new ArrayList<>(List.of(new Parameter().$ref("#/components/parameters/Page"))));
    api.setComponents(new Components().addParameters("Page", new QueryParameter().name("page")));

    // when
    FieldFilterParameterModifier.addParameter(
        api, new PathItem(), operation, FieldFilterApi.class.getMethod("search"));

    // then
    assertThat(operation.getParameters())
        .extracting(
            parameter -> parameter.get$ref() != null ? parameter.get$ref() : parameter.getName())
        .containsExactly("#/components/parameters/Page", "fields");
  }

  private OpenAPI generateOpenApi() throws Exception {
    var bundle =
        OpenApiBundle.builder()
            .withFieldFilterDocumentation()
            .addResourcePackageClass(FieldFilterApi.class)
            .build();
    return Json.mapper().readValue(bundle.generateOpenApiAsJson(), OpenAPI.class);
  }

  private void assertFields(Operation operation) {
    assertThat(operation.getParameters())
        .as("Parameters for %s", operation)
        .singleElement()
        .satisfies(
            parameter -> {
              assertThat(parameter.getName()).isEqualTo("fields");
              assertThat(parameter.getIn()).isEqualTo("query");
              assertThat(parameter.getRequired()).isFalse();
              assertThat(parameter.getSchema().getType()).isEqualTo("string");
            });
  }
}
