package com.aquariux.technical.assessment.trade.exception;

import org.springframework.http.HttpStatus;

public class UnsupportedTradingPairException extends BusinessException {

    public UnsupportedTradingPairException(String pairName) {
        super(HttpStatus.BAD_REQUEST, "UNSUPPORTED_TRADING_PAIR",
                "Trading pair '" + pairName + "' is not supported or not active");
    }
}
