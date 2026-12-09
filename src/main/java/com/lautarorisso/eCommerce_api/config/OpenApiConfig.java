package com.lautarorisso.eCommerce_api.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
public class OpenApiConfig {

  @Bean
  public OpenAPI customOpenAPI() {
    return new OpenAPI()
        .info(new Info()
            .title("eCommerce API")
            .version("1.0")
            .description("API REST para un sistema de e-commerce con carrito de compras, órdenes y autenticación JWT"))
        .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
        .components(new Components()
            .addSecuritySchemes("bearerAuth",
                new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT")));
  }

  private static final String PROBLEM_JSON = "application/problem+json";

  /**
   * Documents every error response as RFC 7807 problem+json with a ready-made example, so Scalar shows
   * what the API really returns for 400/401/403/404/409/429/503 on each endpoint.
   */
  @Bean
  public OpenApiCustomizer problemJsonExamples() {
    return openApi -> {
      if (openApi.getComponents() == null) {
        openApi.setComponents(new Components());
      }
      openApi.getComponents().addSchemas("Problem", new ObjectSchema()
          .description("RFC 7807 problem details")
          .addProperty("type", new StringSchema().example("about:blank"))
          .addProperty("title", new StringSchema().example("Not Found"))
          .addProperty("status", new IntegerSchema().example(404))
          .addProperty("detail", new StringSchema().example("Resource not found"))
          .addProperty("instance", new StringSchema().example("/api/products/999"))
          .addProperty("timestamp", new StringSchema().example("2026-12-07T15:00:00Z"))
          .addProperty("errors", new io.swagger.v3.oas.models.media.ArraySchema()
              .items(new StringSchema()).description("Only for validation errors (400)")
              .example(List.of("email: must be a well-formed email address"))));
      if (openApi.getPaths() == null) {
        return;
      }
      openApi.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
        if (operation.getResponses() == null) {
          return;
        }
        if (requiresLogin(path, method) && !operation.getResponses().containsKey("401")) {
          operation.getResponses().addApiResponse("401", new ApiResponse().description("Missing or invalid token"));
        }
        operation.getResponses().forEach((code, response) -> {
          int status = parse(code);
          if (status >= 400) {
            response.setContent(new Content().addMediaType(PROBLEM_JSON, new MediaType()
                .schema(new Schema<>().$ref("#/components/schemas/Problem"))
                .example(example(status, path))));
          }
        });
      }));
    };
  }

  private static boolean requiresLogin(String path, PathItem.HttpMethod method) {
    if (path.startsWith("/api/auth/") || path.startsWith("/api/payments/webhook") || path.startsWith("/health")) {
      return false;
    }
    boolean publicRead = method == PathItem.HttpMethod.GET
        && (path.startsWith("/api/products") || path.startsWith("/api/categories"));
    return !publicRead;
  }

  private static int parse(String code) {
    try {
      return Integer.parseInt(code);
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  /** The detail each documented error status shows in its example; the title is the status' reason phrase. */
  private static final Map<Integer, String> EXAMPLE_DETAILS = Map.of(
      400, "Validation failed",
      401, "Authentication is required",
      403, "Access denied",
      404, "Resource not found",
      409, "The request conflicts with the current state of the resource",
      429, "Too many attempts. Please try again later.",
      503, "Payments are not configured: set DMH_CLIENT_SECRET");

  private static Map<String, Object> example(int status, String path) {
    HttpStatus known = EXAMPLE_DETAILS.containsKey(status) ? HttpStatus.resolve(status) : null;
    String title = known != null ? known.getReasonPhrase() : HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase();
    String detail = EXAMPLE_DETAILS.getOrDefault(status, "An unexpected error occurred");
    Map<String, Object> example = new LinkedHashMap<>();
    example.put("type", "about:blank");
    example.put("title", title);
    example.put("status", status);
    example.put("detail", detail);
    example.put("instance", path);
    example.put("timestamp", "2026-12-07T15:00:00Z");
    if (status == 400) {
      example.put("errors", List.of("name: must not be blank"));
    }
    return example;
  }
}
