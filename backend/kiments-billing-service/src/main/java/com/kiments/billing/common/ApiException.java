package com.kiments.billing.common;

import org.springframework.http.HttpStatus;

import java.util.Collections;
import java.util.Map;

public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final Map<String, Object> extensions;

    public ApiException(HttpStatus status, String errorCode, String message) {
        this(status, errorCode, message, Collections.emptyMap());
    }

    public ApiException(HttpStatus status, String errorCode, String message, Map<String, Object> extensions) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.extensions = extensions != null ? extensions : Collections.emptyMap();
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
