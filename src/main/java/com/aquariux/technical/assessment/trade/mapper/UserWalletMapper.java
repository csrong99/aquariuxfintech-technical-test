package com.aquariux.technical.assessment.trade.mapper;

import com.aquariux.technical.assessment.trade.dto.internal.UserWalletDto;
import com.aquariux.technical.assessment.trade.entity.UserWallet;
import org.apache.ibatis.annotations.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface UserWalletMapper {
    
    @Select("""
            SELECT s.symbol, s.name, uw.balance 
            FROM symbols s 
            INNER JOIN user_wallets uw ON s.id = uw.symbol_id AND uw.user_id = #{userId} 
            ORDER BY s.symbol
            """)
    List<UserWalletDto> findByUserId(Long userId);

    @Select("""
            SELECT balance FROM user_wallets WHERE user_id = #{userId} AND symbol_id = #{symbolId}
            """)
    BigDecimal findBalance(@Param("userId") Long userId, @Param("symbolId") Long symbolId);

    @Update("""
            UPDATE user_wallets
            SET balance = balance - #{amount}, updated_at = #{updatedAt}
            WHERE user_id = #{userId} AND symbol_id = #{symbolId} AND balance >= #{amount}
            """)
    int debit(@Param("userId") Long userId, @Param("symbolId") Long symbolId,
              @Param("amount") BigDecimal amount, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("""
            UPDATE user_wallets
            SET balance = balance + #{amount}, updated_at = #{updatedAt}
            WHERE user_id = #{userId} AND symbol_id = #{symbolId}
            """)
    int credit(@Param("userId") Long userId, @Param("symbolId") Long symbolId,
               @Param("amount") BigDecimal amount, @Param("updatedAt") LocalDateTime updatedAt);

    @Insert("""
            INSERT INTO user_wallets (user_id, symbol_id, balance, updated_at)
            VALUES (#{userId}, #{symbolId}, #{balance}, #{updatedAt})
            """)
    void insertWallet(UserWallet wallet);
}