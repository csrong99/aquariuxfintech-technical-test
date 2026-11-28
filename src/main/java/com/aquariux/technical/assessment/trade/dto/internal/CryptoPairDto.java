package com.aquariux.technical.assessment.trade.dto.internal;

import lombok.Data;

/**
 * A tradable pair together with its base and quote symbols.
 */
@Data
public class CryptoPairDto {
    private Long id;
    private String pairName;
    private Long baseSymbolId;
    private String baseSymbol;
    private Long quoteSymbolId;
    private String quoteSymbol;
}
