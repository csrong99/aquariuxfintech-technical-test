package com.aquariux.technical.assessment.trade.exception;

import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.Map;

public class InsufficientBalanceException extends BusinessException {

    public InsufficientBalanceException(String symbol, BigDecimal required, BigDecimal available) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_BALANCE",
                "Insufficient " + symbol + " balance: required " + required.toPlainString()
                        + ", available " + available.toPlainString(),
                Map.of("symbol", symbol, "required", required, "available", available));
    }
}
