package com.aquariux.technical.assessment.trade.exception;

import org.springframework.http.HttpStatus;

/**
 * No executable market price is available right now (missing or stale). Transient: the client may retry.
 */
public class PriceUnavailableException extends BusinessException {

    public PriceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "PRICE_UNAVAILABLE", message);
    }
}
