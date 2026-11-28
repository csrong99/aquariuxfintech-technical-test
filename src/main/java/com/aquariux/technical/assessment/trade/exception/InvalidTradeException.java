package com.aquariux.technical.assessment.trade.exception;

import org.springframework.http.HttpStatus;

/**
 * The request is well-formed but cannot be executed as a trade (e.g. its value rounds to zero).
 */
public class InvalidTradeException extends BusinessException {

    public InvalidTradeException(String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_TRADE", message);
    }
}
