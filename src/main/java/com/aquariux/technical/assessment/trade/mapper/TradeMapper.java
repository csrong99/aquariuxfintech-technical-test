package com.aquariux.technical.assessment.trade.mapper;

import com.aquariux.technical.assessment.trade.entity.Trade;
import org.apache.ibatis.annotations.*;

@Mapper
public interface TradeMapper {

    String SELECT_TRADE = """
            SELECT t.id AS id, t.user_id AS userId, t.crypto_pair_id AS cryptoPairId, t.trade_type AS tradeType,
                   t.quantity AS quantity, t.price AS price, t.total_amount AS totalAmount, t.trade_time AS tradeTime,
                   t.client_order_id AS clientOrderId, p.pair_name AS pairName
            FROM trades t
            INNER JOIN crypto_pairs p ON t.crypto_pair_id = p.id
            """;

    @Insert("""
            INSERT INTO trades (user_id, crypto_pair_id, trade_type, quantity, price, total_amount, trade_time, client_order_id)
            VALUES (#{userId}, #{cryptoPairId}, #{tradeType}, #{quantity}, #{price}, #{totalAmount}, #{tradeTime}, #{clientOrderId,jdbcType=VARCHAR})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    void insertTrade(Trade trade);

    @Select(SELECT_TRADE + """
            WHERE t.user_id = #{userId} AND t.client_order_id = #{clientOrderId}
            """)
    Trade findByUserIdAndClientOrderId(@Param("userId") Long userId, @Param("clientOrderId") String clientOrderId);
}