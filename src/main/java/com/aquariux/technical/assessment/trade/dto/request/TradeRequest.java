package com.aquariux.technical.assessment.trade.dto.request;

import com.aquariux.technical.assessment.trade.enums.TradeType;
import jakarta.validation.constraints.*;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class TradeRequest {
    @NotNull
    @Positive
    private Long userId;

    @NotNull
    private TradeType tradeType;

    @NotBlank
    private String pairName;

    @NotNull
    @Positive
    @Digits(integer = 12, fraction = 8)
    private BigDecimal quantity;

    @Size(min = 1, max = 64)
    private String clientOrderId;
}