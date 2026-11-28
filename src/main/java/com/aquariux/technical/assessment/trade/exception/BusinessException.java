package com.aquariux.technical.assessment.trade.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@Getter
public abstract class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final Map<String, Object> properties;

    protected BusinessException(HttpStatus status, String errorCode, String message) {
        this(status, errorCode, message, Map.of());
    }

    protected BusinessException(HttpStatus status, String errorCode, String message, Map<String, Object> properties) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
    }
}

