package org.sdase.commons.server.openapi.apps.fieldfilter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.sdase.commons.server.jackson.EnableFieldFilter;

@Path("/field-filter")
@Produces("application/json")
public interface FieldFilterApi {

  @POST
  @Path("/searches")
  @Operation(summary = "Search")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        content = @Content(schema = @Schema(implementation = Result.class))),
    @ApiResponse(
        responseCode = "422",
        content = @Content(schema = @Schema(implementation = Unfiltered.class)))
  })
  Result search();

  @GET
  @Path("/explicit")
  @Operation(summary = "Search with explicit fields")
  @Parameter(name = "fields", in = ParameterIn.QUERY, description = "Existing documentation")
  Result explicit();

  @GET
  @Path("/reference")
  @Operation(summary = "Search with referenced parameter")
  @Parameter(ref = "#/components/parameters/SelectedFields")
  Result reference();

  @GET
  @Path("/response")
  @Operation(summary = "Search with a Response wrapper")
  @ApiResponse(
      responseCode = "200",
      content = @Content(schema = @Schema(implementation = Result.class)))
  Response response();

  @GET
  @Path("/list")
  @Operation(summary = "List annotated resources")
  List<Result> list();

  @GET
  @Path("/text")
  @Produces("text/plain")
  @Operation(summary = "Text response")
  Result text();

  @GET
  @Path("/different-schema")
  @Operation(summary = "Explicitly documented response")
  @ApiResponse(
      responseCode = "200",
      content = @Content(schema = @Schema(implementation = Unfiltered.class)))
  Result differentSchema();

  @GET
  @Path("/mixed-responses")
  @Operation(summary = "Different response types")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = Unfiltered.class))),
    @ApiResponse(
        responseCode = "201",
        content =
            @Content(mediaType = "text/plain", schema = @Schema(implementation = Result.class)))
  })
  Result mixedResponses();

  @GET
  @Path("/unfiltered")
  @Operation(summary = "Unfiltered response")
  Unfiltered unfiltered();

  @EnableFieldFilter
  class Result {
    public long totalResults;
  }

  class Unfiltered {
    public long totalResults;
  }
}
