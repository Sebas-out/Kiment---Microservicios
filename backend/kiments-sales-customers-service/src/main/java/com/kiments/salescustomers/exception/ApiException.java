package com.kiments.salescustomers.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final Map<String, Object> extensions;

    public ApiException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.extensions = Map.of();
    }

    public ApiException(HttpStatus status, String errorCode, String message, Map<String, Object> extensions) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.extensions = extensions != null ? extensions : Map.of();
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public Map<String, Object> getExtensions() {
        return extensions;
    }
}
