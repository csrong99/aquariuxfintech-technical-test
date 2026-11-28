package com.aquariux.technical.assessment.trade.exception;

import org.springframework.http.HttpStatus;

public class DuplicateClientOrderIdException extends BusinessException {

    public DuplicateClientOrderIdException(String clientOrderId) {
        super(HttpStatus.CONFLICT, "DUPLICATE_CLIENT_ORDER_ID",
                "clientOrderId '" + clientOrderId + "' was already used for a different trade");
    }
}
