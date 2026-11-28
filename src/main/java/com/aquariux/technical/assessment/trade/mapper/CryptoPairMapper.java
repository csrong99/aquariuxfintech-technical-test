package com.aquariux.technical.assessment.trade.mapper;

import com.aquariux.technical.assessment.trade.dto.internal.CryptoPairDto;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CryptoPairMapper {
    
    @Select("""
            SELECT id FROM crypto_pairs WHERE pair_name = #{pairName}
            """)
    Long findIdByPairName(String pairName);

    @Select("""
            SELECT cp.id AS id, cp.pair_name AS pairName,
                   cp.base_symbol_id AS baseSymbolId, bs.symbol AS baseSymbol,
                   cp.quote_symbol_id AS quoteSymbolId, qs.symbol AS quoteSymbol
            FROM crypto_pairs cp
            INNER JOIN symbols bs ON cp.base_symbol_id = bs.id
            INNER JOIN symbols qs ON cp.quote_symbol_id = qs.id
            WHERE cp.pair_name = #{pairName}
              AND cp.active = TRUE AND bs.active = TRUE AND qs.active = TRUE
            """)
    CryptoPairDto findActiveByPairName(String pairName);
}