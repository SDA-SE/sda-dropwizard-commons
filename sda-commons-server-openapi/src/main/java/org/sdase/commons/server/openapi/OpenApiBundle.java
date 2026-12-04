package org.sdase.commons.server.openapi;

import static io.swagger.v3.oas.integration.api.OpenApiContext.OPENAPI_CONTEXT_ID_PREFIX;
import static java.util.Objects.requireNonNull;
import static org.apache.commons.lang3.Validate.notBlank;
import static org.sdase.commons.server.dropwizard.lifecycle.ManagedShutdownListener.onShutdown;

import io.dropwizard.core.Configuration;
import io.dropwizard.core.ConfiguredBundle;
import io.dropwizard.core.server.AbstractServerFactory;
import io.dropwizard.core.server.ServerFactory;
import io.dropwizard.core.setup.Bootstrap;
import io.dropwizard.core.setup.Environment;
import io.swagger.v3.oas.integration.SwaggerConfiguration;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.handler.CrossOriginHandler;
import org.eclipse.jetty.util.Callback;
import org.glassfish.jersey.internal.MapPropertiesDelegate;
import org.glassfish.jersey.message.internal.OutboundJaxrsResponse;
import org.glassfish.jersey.server.ContainerRequest;
import org.glassfish.jersey.server.internal.routing.UriRoutingContext;
import org.sdase.commons.optional.server.openapi.parameter.embed.EmbedParameterModifier;
import org.sdase.commons.optional.server.openapi.sort.OpenAPISorter;
import org.sdase.commons.server.openapi.filter.OpenAPISpecFilterSet;
import org.sdase.commons.server.openapi.filter.ServerUrlFilter;
import org.sdase.commons.server.openapi.hal.HalLinkDescriptionModifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A bundle used to generate and serve API-first or code-first OpenAPI 3 files at the {@code
 * openapi.yaml} or {@code openapi.json} HTTP resources.
 *
 * <p>Example Usage:
 *
 * <p>Minimal
 *
 * <pre><code>
 *  &#64;OpenAPIDefinition(info = @Info(title = "An example application"))
 *  public class ExampleApplication extends Application&lt;Configuration&gt; {
 *
 *    // ...
 *
 *    &#64;Override
 *    public void initialize(Bootstrap&lt;Configuration&gt; bootstrap) {
 *      // ...
 *      bootstrap.addBundle(
 *        OpenApiBundle.builder()
 *          .addResourcePackageClass(getClass())
 *          .build());
 *    }
 *  }
 * </code></pre>
 */
public final class OpenApiBundle implements ConfiguredBundle<Configuration> {
  private static final Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private static final AtomicInteger UNIQUE_ID_COUNTER = new AtomicInteger();

  // https://www.dropwizard.io/en/release-2.0.x/manual/configuration.html
  private static final String DROPWIZARD_DEFAULT_ROOT_PATH = "/*";

  private final Set<String> resourcePackages;
  private final OpenAPI existingOpenAPI;
  private final boolean fieldFilterDocumentation;

  public static InitialBuilder builder() {
    return new Builder();
  }

  public OpenApiBundle(Set<String> resourcePackages, OpenAPI existingOpenAPI) {
    this(resourcePackages, existingOpenAPI, false);
  }

  private OpenApiBundle(
      Set<String> resourcePackages, OpenAPI existingOpenAPI, boolean fieldFilterDocumentation) {
    this.resourcePackages = resourcePackages;
    this.existingOpenAPI = existingOpenAPI;
    this.fieldFilterDocumentation = fieldFilterDocumentation;
  }

  @Override
  public void initialize(Bootstrap<?> bootstrap) {
    // no initialization needed
  }

  @Override
  public void run(Configuration configuration, Environment environment) {
    // Get a new ID to register the openapi file in a unique context that is
    // not reused by another instance of this class. The context is registered on the first request
    // to {@link OpenApiResource} (or {@link ContextIdOpenApiResource}).
    String instanceId = Integer.toString(UNIQUE_ID_COUNTER.incrementAndGet());

    // Register a filter that adds a correct server url
    ServerUrlFilter serverUrlFilter = new ServerUrlFilter();
    environment.jersey().register(serverUrlFilter);
    OpenAPISpecFilterSet.register(serverUrlFilter);
    environment.lifecycle().manage(onShutdown(OpenAPISpecFilterSet::clear));

    // Register the resource that handles the openapi.{json|yaml} requests
    environment.jersey().register(createOpenApiResource(instanceId));

    // Allow CORS to access (via wildcard) from Swagger UI/editor
    String basePath = determineBasePath(configuration);

    // Create the CORS handler
    CrossOriginHandler corsHandler = createCrossOriginHandler(basePath);

    environment.getApplicationContext().insertHandler(corsHandler);

    LOG.info(
        "Initialized OpenAPI with base path '{}' and resource packages: '{}'",
        basePath,
        resourcePackages);
  }

  private CrossOriginHandler createCrossOriginHandler(String basePath) {
    String filterBasePath = basePath.endsWith("/") ? basePath : basePath + "/"; // NOSONAR

    CrossOriginHandler originHandler = createOriginHandler(filterBasePath);
    originHandler.setAllowedOriginPatterns(Set.of(".*"));
    originHandler.setAllowCredentials(true);
    originHandler.setDeliverPreflightRequests(false);

    return originHandler;
  }

  private CrossOriginHandler createOriginHandler(String filterBasePath) {
    return new CrossOriginHandler() {
      @Override
      public boolean handle(Request request, Response response, Callback callback)
          throws Exception {
        String path = request.getHttpURI().getPath();
        if (path.endsWith(filterBasePath + "openapi.yaml")
            || path.endsWith(filterBasePath + "openapi.json")) {
          return super.handle(request, response, callback);
        } else {
          // pass through to the next handler without adding CORS headers
          if (getHandler() != null) {
            return getHandler().handle(request, response, callback);
          }
        }
        return true;
      }
    };
  }

  private ContextIdOpenApiResource createOpenApiResource(String instanceId) {
    var openApiConfiguration =
        new SwaggerConfiguration()
            .openAPI(existingOpenAPI != null ? existingOpenAPI : new OpenAPI())
            .prettyPrint(true)
            .resourcePackages(resourcePackages)
            .readAllResources(false)
            .sortOutput(true)
            .filterClass(OpenAPISpecFilterSet.class.getName());

    if (fieldFilterDocumentation) {
      openApiConfiguration.readerClass(FieldFilterOpenApiReader.class.getName());
    }

    ContextIdOpenApiResource result = new ContextIdOpenApiResource();
    result.contextId(OPENAPI_CONTEXT_ID_PREFIX + instanceId);
    result.openApiConfiguration(openApiConfiguration);
    return result;
  }

  /**
   * This method can be used to generate the OpenAPI specification as YAML
   *
   * @return the OpenAPI specification as YAML
   */
  public String generateOpenApiAsYaml() throws Exception {
    return generateOpenApi("yaml");
  }

  /**
   * This method can be used to generate the OpenAPI specification as JSON
   *
   * @return the OpenAPI specification as JSON
   */
  public String generateOpenApiAsJson() throws Exception {
    return generateOpenApi("json");
  }

  /**
   * This method can be used to generate the OpenAPI specification as JSON or YAML.
   *
   * @param type the type of the specification, either 'json' or 'yaml'
   * @return the OpenAPI specification as JSON or YAML
   */
  private String generateOpenApi(String type) throws Exception {
    var uriInfo = mockUriInfo(type);
    var resource = createOpenApiResource(UUID.randomUUID().toString());
    try (var response = resource.getOpenApi(null, uriInfo, type)) {
      OutboundJaxrsResponse outboundJaxrsResponse = (OutboundJaxrsResponse) response;
      return (String) outboundJaxrsResponse.getContext().getEntity();
    }
  }

  private UriRoutingContext mockUriInfo(String type) {
    var containerRequest =
        new ContainerRequest(
            URI.create("http://localhost"),
            URI.create("http://localhost/api/openapi." + type),
            "GET",
            null,
            new MapPropertiesDelegate(),
            null);

    return new UriRoutingContext(containerRequest);
  }

  private String determineBasePath(Configuration configuration) {
    ServerFactory serverFactory = configuration.getServerFactory();

    if (serverFactory instanceof AbstractServerFactory abstractServerFactory) {
      String basePath =
          abstractServerFactory.getJerseyRootPath().orElse(DROPWIZARD_DEFAULT_ROOT_PATH);

      // fix base path by removing '/*' at the end so swagger-ui can resolve it
      return "/*".equals(basePath) ? "/" : basePath.replaceAll("^(.*)/\\*$", "$1");
    }

    return "/api";
  }

  public interface InitialBuilder {

    /**
     * Documents the {@code fields} query parameter for filterable response types.
     *
     * @return the builder
     */
    default FinalBuilder withFieldFilterDocumentation() {
      throw new UnsupportedOperationException("Field filter documentation is not supported");
    }

    /**
     * Use an existing OpenAPI 3 specification as base for the generation.
     *
     * <p>Note that the OpenAPI annotations always override values from the files if classes are
     * registered with {@link #addResourcePackage(String)} or {@link
     * #addResourcePackageClass(Class)}.
     *
     * <p>The postprocessing will also be done for these files, including sorting, embed parameter,
     * and server baseurl.
     *
     * @param openApiJsonOrYaml the OpenAPI 3 specification as json or yaml
     * @return the builder
     * @see EmbedParameterModifier
     * @see org.sdase.commons.optional.server.openapi.sort.SorterModifier
     * @see ServerUrlFilter
     */
    FinalBuilder withExistingOpenAPI(String openApiJsonOrYaml);

    /**
     * Reads an existing OpenAPI 3 specification from the given classpath resource and provide it to
     * {@link #withExistingOpenAPI(String)}
     *
     * @param path the path to an OpenAPI 3 YAML or JSON file in the classpath.
     * @return the builder
     * @see #withExistingOpenAPI(String)
     */
    default FinalBuilder withExistingOpenAPIFromClasspathResource(String path) {
      try (Scanner scanner =
          new Scanner(getClass().getResourceAsStream(path), StandardCharsets.UTF_8)) {
        return this.withExistingOpenAPI(scanner.useDelimiter("\\A").next());
      }
    }

    /**
     * Adds a package to the packages Swagger should scan to pick up resources.
     *
     * @param resourcePackage the package to be scanned; not null
     * @return the builder
     * @throws NullPointerException if resourcePackage is null
     * @throws IllegalArgumentException if resourcePackage is empty
     * @see <a
     *     href="https://github.com/swagger-api/swagger-core/wiki/Swagger-Core-RESTEasy-2.X-Project-Setup#using-swaggers-beanconfig">Swagger's
     *     BeanConfig</a>
     */
    FinalBuilder addResourcePackage(String resourcePackage);

    /**
     * Adds the package of the given class to the packages Swagger should scan to pick up resources.
     *
     * @param resourcePackageClass the class whose package should be scanned; not null
     * @return the builder
     * @throws NullPointerException if resourcePackageClass is null
     * @see <a
     *     href="https://github.com/swagger-api/swagger-core/wiki/Swagger-Core-RESTEasy-2.X-Project-Setup#using-swaggers-beanconfig">Swagger's
     *     BeanConfig</a>
     */
    FinalBuilder addResourcePackageClass(Class<?> resourcePackageClass);
  }

  public interface FinalBuilder extends InitialBuilder {

    OpenApiBundle build();
  }

  public static final class Builder implements InitialBuilder, FinalBuilder {

    private final Set<String> resourcePackages;

    private OpenAPI existingOpenAPI;
    private boolean fieldFilterDocumentation;

    Builder() {
      resourcePackages = new LinkedHashSet<>();
      addResourcePackageClass(HalLinkDescriptionModifier.class);
      addResourcePackageClass(EmbedParameterModifier.class);
      addResourcePackageClass(OpenAPISorter.class);
    }

    @Override
    public Builder addResourcePackage(String resourcePackage) {
      notBlank(resourcePackage, "resourcePackage");
      resourcePackages.add(resourcePackage);
      return this;
    }

    @Override
    public Builder addResourcePackageClass(Class<?> resourcePackageClass) {
      resourcePackages.add(getResourcePackage(resourcePackageClass));
      return this;
    }

    @Override
    public Builder withFieldFilterDocumentation() {
      try {
        Class.forName(
            "org.sdase.commons.server.jackson.EnableFieldFilter",
            false,
            OpenApiBundle.class.getClassLoader());
      } catch (ClassNotFoundException e) {
        throw new IllegalStateException(
            "Field filter documentation requires sda-commons-server-jackson", e);
      }
      fieldFilterDocumentation = true;
      return this;
    }

    @Override
    public Builder withExistingOpenAPI(String openApiJsonOrYaml) {
      OpenAPIV3Parser openAPIV3Parser = new OpenAPIV3Parser();
      existingOpenAPI = openAPIV3Parser.readContents(openApiJsonOrYaml).getOpenAPI().servers(null);
      return this;
    }

    @Override
    public OpenApiBundle build() {
      return new OpenApiBundle(resourcePackages, existingOpenAPI, fieldFilterDocumentation);
    }

    private String getResourcePackage(Class<?> resourcePackageClass) {
      return requireNonNull(resourcePackageClass, "resourcePackageClass").getPackage().getName();
    }
  }
}
