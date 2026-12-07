package com.lautarorisso.eCommerce_api.exceptions;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Builds RFC 7807 (application/problem+json) responses, both for controllers
 * (through {@link GlobalExceptionHandler}) and for servlet filters that write the response by hand.
 */
public final class Problems {

  public static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

  private Problems() {
  }

  public static ProblemDetail of(HttpStatusCode status, String title, String detail, String path) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    problem.setType(URI.create("about:blank"));
    if (path != null) {
      problem.setInstance(URI.create(path));
    }
    problem.setProperty("timestamp", Instant.now().toString());
    return problem;
  }

  public static ProblemDetail of(HttpStatus status, String detail, HttpServletRequest request) {
    return of(status, status.getReasonPhrase(), detail, request.getRequestURI());
  }

  public static void write(HttpServletRequest request, HttpServletResponse response,
      HttpStatus status, String detail) throws IOException {
    response.setStatus(status.value());
    response.setContentType(PROBLEM_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");
    response.getWriter().write(json(status, detail, request.getRequestURI()));
  }

  private static String json(HttpStatus status, String detail, String path) {
    return "{\"type\":\"about:blank\",\"title\":\"" + escape(status.getReasonPhrase())
        + "\",\"status\":" + status.value()
        + ",\"detail\":\"" + escape(detail)
        + "\",\"instance\":\"" + escape(path)
        + "\",\"timestamp\":\"" + Instant.now() + "\"}";
  }

  private static String escape(String value) {
    if (value == null) {
      return "";
    }
    return value.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
  }

  private static final String PROBLEM_JSON_VALUE = MediaType.APPLICATION_PROBLEM_JSON_VALUE;
}
