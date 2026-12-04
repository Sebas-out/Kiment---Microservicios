package com.kiments.salescustomers.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.Instant;
import java.util.*;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("ApiException [{}]: code={}, message={}", correlationId, ex.getErrorCode(), ex.getMessage());

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
        problem.setType(URI.create("urn:kiments:error:" + ex.getErrorCode().toLowerCase()));
        problem.setTitle(ex.getErrorCode());
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", ex.getErrorCode());
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);

        if (ex.getExtensions() != null && !ex.getExtensions().isEmpty()) {
            ex.getExtensions().forEach(problem::setProperty);
        }

        return ResponseEntity.status(ex.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidationException(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("Validation error [{}]: {} field errors", correlationId, ex.getBindingResult().getFieldErrorCount());

        List<Map<String, String>> invalidParams = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            invalidParams.add(Map.of(
                    "name", fieldError.getField(),
                    "reason", fieldError.getDefaultMessage() != null ? fieldError.getDefaultMessage() : "Dato inválido"
            ));
        }

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Los datos enviados no son válidos");
        problem.setType(URI.create("urn:kiments:error:validation_error"));
        problem.setTitle("VALIDATION_ERROR");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", "VALIDATION_ERROR");
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);
        problem.setProperty("invalidParams", invalidParams);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ProblemDetail> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        String headerName = ex.getHeaderName();
        String code = "Idempotency-Key".equalsIgnoreCase(headerName) ? "MISSING_IDEMPOTENCY_KEY" : "MISSING_HEADER";

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Cabecera requerida ausente: " + headerName);
        problem.setType(URI.create("urn:kiments:error:" + code.toLowerCase()));
        problem.setTitle(code);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("Access denied [{}]: {}", correlationId, ex.getMessage());

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "No posee los permisos necesarios para realizar esta acción");
        problem.setType(URI.create("urn:kiments:error:access_denied"));
        problem.setTitle("ACCESS_DENIED");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", "ACCESS_DENIED");
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);

        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthenticationException(AuthenticationException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("Authentication failed [{}]: {}", correlationId, ex.getMessage());

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Sesión no autenticada o token inválido");
        problem.setType(URI.create("urn:kiments:error:unauthorized"));
        problem.setTitle("UNAUTHORIZED");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", "UNAUTHORIZED");
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(OptimisticLockingFailureException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("Optimistic locking conflict [{}]: {}", correlationId, ex.getMessage());

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "El registro fue modificado por otra transacción concurrente. Recargue e intente nuevamente.");
        problem.setType(URI.create("urn:kiments:error:concurrent_modification"));
        problem.setTitle("CONCURRENT_MODIFICATION");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", "CONCURRENT_MODIFICATION");
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);

        return ResponseEntity.status(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrityViolation(DataIntegrityViolationException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("Data integrity violation [{}]: {}", correlationId, ex.getMostSpecificCause().getMessage());

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "La operación entra en conflicto con un registro existente o una restricción de unicidad.");
        problem.setType(URI.create("urn:kiments:error:data_integrity_conflict"));
        problem.setTitle("DATA_INTEGRITY_CONFLICT");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", "DATA_INTEGRITY_CONFLICT");
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);

        return ResponseEntity.status(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.error("Unexpected internal server error [{}]", correlationId, ex);

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Ha ocurrido un error interno en el servidor. Comuníquese con soporte.");
        problem.setType(URI.create("urn:kiments:error:internal_error"));
        problem.setTitle("INTERNAL_ERROR");
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", "INTERNAL_ERROR");
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("X-Correlation-Id", correlationId)
                .body(problem);
    }

    private String resolveCorrelationId(HttpServletRequest request) {
        String correlationId = request.getHeader("X-Correlation-Id");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        }
        return correlationId;
    }
}
