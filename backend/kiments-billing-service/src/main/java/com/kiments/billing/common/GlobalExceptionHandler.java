package com.kiments.billing.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    public static final String CORRELATION_HEADER = "X-Correlation-Id";

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("ApiException [{}]: code={}, status={}", correlationId, ex.getErrorCode(), ex.getStatus().value());

        ProblemDetail problem = baseProblem(ex.getStatus(), ex.getErrorCode(), ex.getMessage(), request, correlationId);
        ex.getExtensions().forEach(problem::setProperty);
        return buildResponse(ex.getStatus(), correlationId, problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        List<Map<String, String>> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();

        ProblemDetail problem = baseProblem(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Los datos enviados no cumplen las validaciones requeridas",
                request,
                correlationId
        );
        problem.setProperty("fieldErrors", fieldErrors);
        return buildResponse(HttpStatus.BAD_REQUEST, correlationId, problem);
    }

    @ExceptionHandler({
            ConstraintViolationException.class,
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ProblemDetail> handleBadRequest(Exception ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        ProblemDetail problem = baseProblem(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST",
                "La solicitud contiene parámetros o formato inválido",
                request,
                correlationId
        );
        if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
            problem.setProperty("parameter", mismatch.getName());
        }
        return buildResponse(HttpStatus.BAD_REQUEST, correlationId, problem);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ProblemDetail> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        String code = "Idempotency-Key".equalsIgnoreCase(ex.getHeaderName())
                ? "MISSING_IDEMPOTENCY_KEY"
                : "MISSING_HEADER";
        ProblemDetail problem = baseProblem(
                HttpStatus.BAD_REQUEST,
                code,
                "Cabecera requerida ausente: " + ex.getHeaderName(),
                request,
                correlationId
        );
        return buildResponse(HttpStatus.BAD_REQUEST, correlationId, problem);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaxUpload(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        ProblemDetail problem = baseProblem(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "FILE_TOO_LARGE",
                "El archivo excede el tamaño máximo permitido",
                request,
                correlationId
        );
        return buildResponse(HttpStatus.PAYLOAD_TOO_LARGE, correlationId, problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        ProblemDetail problem = baseProblem(
                HttpStatus.FORBIDDEN,
                "ACCESS_DENIED",
                "No posee permisos suficientes para realizar esta operación",
                request,
                correlationId
        );
        return buildResponse(HttpStatus.FORBIDDEN, correlationId, problem);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        ProblemDetail problem = baseProblem(
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Sesión no autenticada o token inválido",
                request,
                correlationId
        );
        return buildResponse(HttpStatus.UNAUTHORIZED, correlationId, problem);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(OptimisticLockingFailureException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        ProblemDetail problem = baseProblem(
                HttpStatus.CONFLICT,
                "CONCURRENT_MODIFICATION",
                "El registro fue modificado concurrentemente. Recargue e intente nuevamente.",
                request,
                correlationId
        );
        return buildResponse(HttpStatus.CONFLICT, correlationId, problem);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.warn("Data integrity violation [{}]", correlationId);
        ProblemDetail problem = baseProblem(
                HttpStatus.CONFLICT,
                "DATA_INTEGRITY_CONFLICT",
                "La operación entra en conflicto con un registro o restricción existente.",
                request,
                correlationId
        );
        return buildResponse(HttpStatus.CONFLICT, correlationId, problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        String correlationId = resolveCorrelationId(request);
        log.error("Unexpected error [{}]: {}", correlationId, ex.getClass().getSimpleName(), ex);
        ProblemDetail problem = baseProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "Ocurrió un error interno inesperado. Utilice el correlationId para soporte.",
                request,
                correlationId
        );
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, correlationId, problem);
    }

    private ProblemDetail baseProblem(HttpStatus status, String code, String detail,
                                      HttpServletRequest request, String correlationId) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:kiments:error:" + code.toLowerCase()));
        problem.setTitle(code);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("correlationId", correlationId);
        return problem;
    }

    private ResponseEntity<ProblemDetail> buildResponse(HttpStatus status, String correlationId, ProblemDetail problem) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header(CORRELATION_HEADER, correlationId)
                .body(problem);
    }

    private Map<String, String> toFieldError(FieldError error) {
        return Map.of(
                "field", error.getField(),
                "message", error.getDefaultMessage() != null ? error.getDefaultMessage() : "Valor inválido"
        );
    }

    public static String resolveCorrelationId(HttpServletRequest request) {
        String header = request.getHeader(CORRELATION_HEADER);
        if (header != null && !header.isBlank() && header.length() <= 100) {
            return header.trim();
        }
        return UUID.randomUUID().toString();
    }
}
