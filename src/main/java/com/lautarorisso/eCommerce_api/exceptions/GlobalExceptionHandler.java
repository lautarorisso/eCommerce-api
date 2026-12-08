package com.lautarorisso.eCommerce_api.exceptions;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

  private ResponseEntity<ProblemDetail> problem(HttpStatusCode status, String detail, HttpServletRequest request) {
    HttpStatus resolved = HttpStatus.resolve(status.value());
    String title = resolved != null ? resolved.getReasonPhrase() : "Error";
    return ResponseEntity.status(status).contentType(Problems.PROBLEM_JSON)
        .body(Problems.of(status, title, detail, request.getRequestURI()));
  }

  @ExceptionHandler(ResourceNotFoundException.class)
  public ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException ex, HttpServletRequest req) {
    log.warn("Resource not found: {}", ex.getMessage());
    return problem(HttpStatus.NOT_FOUND, ex.getMessage(), req);
  }

  @ExceptionHandler(DuplicateResourceException.class)
  public ResponseEntity<ProblemDetail> handleDuplicate(DuplicateResourceException ex, HttpServletRequest req) {
    log.warn("Duplicate resource: {}", ex.getMessage());
    return problem(HttpStatus.CONFLICT, ex.getMessage(), req);
  }

  @ExceptionHandler(InsufficientResourcesException.class)
  public ResponseEntity<ProblemDetail> handleInsufficient(InsufficientResourcesException ex, HttpServletRequest req) {
    log.warn("Insufficient resources: {}", ex.getMessage());
    return problem(HttpStatus.CONFLICT, ex.getMessage(), req);
  }

  @ExceptionHandler(InvalidOperationException.class)
  public ResponseEntity<ProblemDetail> handleBadRequest(InvalidOperationException ex, HttpServletRequest req) {
    log.warn("Invalid operation: {}", ex.getMessage());
    return problem(HttpStatus.BAD_REQUEST, ex.getMessage(), req);
  }

  @ExceptionHandler(BadCredentialsException.class)
  public ResponseEntity<ProblemDetail> handleBadCredentials(BadCredentialsException ex, HttpServletRequest req) {
    log.warn("Bad credentials attempt");
    return problem(HttpStatus.UNAUTHORIZED, "Bad credentials", req);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest req) {
    log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
    return problem(HttpStatus.CONFLICT,
        "A record with the same unique value already exists (it may belong to a deleted record)", req);
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest req) {
    List<String> errors = ex.getConstraintViolations().stream()
        .map(v -> v.getPropertyPath() + ": " + v.getMessage())
        .toList();
    log.warn("Constraint violation: {}", errors);
    return validation(errors, req);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ProblemDetail> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest req) {
    log.warn("Illegal argument: {}", ex.getMessage());
    return problem(HttpStatus.BAD_REQUEST, ex.getMessage(), req);
  }

  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest req) {
    log.warn("Access denied: {}", ex.getMessage());
    return problem(HttpStatus.FORBIDDEN, "Access denied", req);
  }

  @ExceptionHandler(IllegalStateException.class)
  public ResponseEntity<ProblemDetail> handleIllegalState(IllegalStateException ex, HttpServletRequest req) {
    log.warn("Illegal state: {}", ex.getMessage());
    return problem(HttpStatus.CONFLICT, ex.getMessage(), req);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ProblemDetail> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpServletRequest req) {
    log.warn("Malformed JSON request body");
    return problem(HttpStatus.BAD_REQUEST, "Malformed JSON request body", req);
  }

  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<ProblemDetail> handleMissingParam(MissingServletRequestParameterException ex, HttpServletRequest req) {
    log.warn("Missing request parameter: {}", ex.getMessage());
    return problem(HttpStatus.BAD_REQUEST, ex.getMessage(), req);
  }

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
    log.warn("Type mismatch for parameter '{}': {}", ex.getName(), ex.getValue());
    return problem(HttpStatus.BAD_REQUEST,
        "Invalid value for parameter '%s': %s".formatted(ex.getName(), ex.getValue()), req);
  }

  @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
  public ResponseEntity<ProblemDetail> handleOptimisticLocking(ObjectOptimisticLockingFailureException ex, HttpServletRequest req) {
    log.warn("Optimistic locking failure: {}", ex.getMessage());
    return problem(HttpStatus.CONFLICT, "Concurrent modification detected. Please retry.", req);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest req) {
    List<String> errors = ex.getBindingResult().getFieldErrors().stream()
        .map(error -> error.getField() + ": " + error.getDefaultMessage())
        .toList();
    log.warn("Validation failed: {}", errors);
    return validation(errors, req);
  }

  private ResponseEntity<ProblemDetail> validation(List<String> errors, HttpServletRequest req) {
    ResponseEntity<ProblemDetail> response = problem(HttpStatus.BAD_REQUEST, "Validation failed", req);
    response.getBody().setProperty("errors", errors);
    return response;
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ProblemDetail> handleGenericException(Exception ex, HttpServletRequest req) {
    if (ex instanceof ErrorResponse frameworkError) {
      HttpStatusCode status = frameworkError.getStatusCode();
      log.warn("Request error ({}): {}", status.value(), ex.getMessage());
      String detail = status.value() == HttpStatus.NOT_FOUND.value() ? "Resource not found" : ex.getMessage();
      return problem(status, detail, req);
    }
    log.error("Unexpected error: {}", ex.getMessage(), ex);
    return problem(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", req);
  }
}
