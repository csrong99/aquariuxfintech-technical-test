package com.aquariux.technical.assessment.trade.service.impl;

import com.aquariux.technical.assessment.trade.dto.internal.CryptoPairDto;
import com.aquariux.technical.assessment.trade.dto.internal.UserWalletDto;
import com.aquariux.technical.assessment.trade.dto.request.TradeRequest;
import com.aquariux.technical.assessment.trade.dto.response.TradeResponse;
import com.aquariux.technical.assessment.trade.entity.CryptoPrice;
import com.aquariux.technical.assessment.trade.entity.Trade;
import com.aquariux.technical.assessment.trade.entity.UserWallet;
import com.aquariux.technical.assessment.trade.enums.TradeType;
import com.aquariux.technical.assessment.trade.exception.*;
import com.aquariux.technical.assessment.trade.mapper.*;
import com.aquariux.technical.assessment.trade.service.TradeServiceInterface;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class TradeServiceImpl implements TradeServiceInterface {

    static final int AMOUNT_SCALE = 8;

    private final TradeMapper tradeMapper;
    private final UserMapper userMapper;
    private final CryptoPairMapper cryptoPairMapper;
    private final CryptoPriceMapper cryptoPriceMapper;
    private final UserWalletMapper userWalletMapper;
    // Add additional beans here if needed for your implementation

    @Override
    @Transactional
    public TradeResponse executeTrade(TradeRequest tradeRequest) {
        Long userId = tradeRequest.getUserId();
        TradeType tradeType = tradeRequest.getTradeType();
        String pairName = tradeRequest.getPairName().trim().toUpperCase(Locale.ROOT);
        BigDecimal quantity = tradeRequest.getQuantity();

        CryptoPairDto pair = cryptoPairMapper.findActiveByPairName(pairName);
        if (pair == null) {
            log.error("Trade execution failed: Invalid or inactive {}", pairName);
            throw new UnsupportedTradingPairException(pairName);
        }

        if (userMapper.lockById(userId) == null) {
            throw new UserNotFoundException(userId);
        }

        if (tradeRequest.getClientOrderId() != null) {
            Trade existing = tradeMapper.findByUserIdAndClientOrderId(userId, tradeRequest.getClientOrderId());
            if (existing != null) {
                return replay(existing, pair, tradeType, quantity);
            }
        }


        LocalDateTime now = LocalDateTime.now();

        CryptoPrice quote = getExecutableQuote(pair);
        BigDecimal price = tradeType == TradeType.BUY ? quote.getAskPrice() : quote.getBidPrice();
        RoundingMode rounding = tradeType == TradeType.BUY ? RoundingMode.UP : RoundingMode.DOWN;
        BigDecimal totalAmount = quantity.multiply(price).setScale(AMOUNT_SCALE, rounding);
        if (totalAmount.signum() <= 0) {
            throw new InvalidTradeException("Trade value rounds to zero " + pair.getQuoteSymbol() + "; increase the quantity");
        }

        if (tradeType == TradeType.BUY) {
            debit(userId, pair.getQuoteSymbolId(), pair.getQuoteSymbol(), totalAmount, now);
            credit(userId, pair.getBaseSymbolId(), quantity, now);
        } else {
            debit(userId, pair.getBaseSymbolId(), pair.getBaseSymbol(), quantity, now);
            credit(userId, pair.getQuoteSymbolId(), totalAmount, now);
        }

        Trade trade = new Trade();
        trade.setUserId(userId);
        trade.setCryptoPairId(pair.getId());
        trade.setTradeType(tradeType.name());
        trade.setQuantity(quantity);
        trade.setPrice(price);
        trade.setTotalAmount(totalAmount);
        trade.setTradeTime(now);
        trade.setClientOrderId(tradeRequest.getClientOrderId());
        trade.setPairName(pairName);
        tradeMapper.insertTrade(trade);

        log.info("Executed trade id={} user={} {} {} {} @ {} total={} {} (priceId={})",
                trade.getId(), userId, tradeType, quantity.toPlainString(), pair.getBaseSymbol(),
                price.toPlainString(), totalAmount.toPlainString(), pair.getQuoteSymbol(), quote.getId());

        return toResponse(trade);
    }

    private CryptoPrice getExecutableQuote(CryptoPairDto pair) {
        CryptoPrice quote = cryptoPriceMapper.findLatestByCryptoPairId(pair.getId());
        if (quote == null || !isPositive(quote.getBidPrice()) || !isPositive(quote.getAskPrice())) {
            throw new PriceUnavailableException("No market price available for " + pair.getPairName());
        }
        return quote;
    }

    private static boolean isPositive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }

    private void debit(Long userId, Long symbolId, String symbol, BigDecimal amount, LocalDateTime now) {
        // Conditional update: succeeds only if the balance covers the amount, so a wallet can never go negative
        if (userWalletMapper.debit(userId, symbolId, amount, now) == 0) {
            BigDecimal available = userWalletMapper.findBalance(userId, symbolId);
            throw new InsufficientBalanceException(symbol, amount, available != null ? available : BigDecimal.ZERO);
        }
    }

    private void credit(Long userId, Long symbolId, BigDecimal amount, LocalDateTime now) {
        if (userWalletMapper.credit(userId, symbolId, amount, now) == 0) {
            // Wallet records are created only when a user first acquires an asset
            UserWallet wallet = new UserWallet();
            wallet.setUserId(userId);
            wallet.setSymbolId(symbolId);
            wallet.setBalance(amount);
            wallet.setUpdatedAt(now);
            userWalletMapper.insertWallet(wallet);
        }
    }

    private TradeResponse toResponse(Trade trade) {
        TradeResponse response = new TradeResponse();
        response.setClientOrderId(trade.getClientOrderId());
        response.setTradeId(trade.getId());
        response.setUserId(trade.getUserId());
        response.setTradeType(TradeType.valueOf(trade.getTradeType()));
        response.setQuantity(trade.getQuantity());
        response.setPrice(trade.getPrice());
        response.setTotalAmount(trade.getTotalAmount());
        response.setTradeTime(trade.getTradeTime());
        response.setPairName(trade.getPairName());
        return response;
    }

    private TradeResponse replay(Trade existing, CryptoPairDto pair, TradeType tradeType, BigDecimal quantity) {
        boolean sameOrder = Objects.equals(existing.getCryptoPairId(), pair.getId())
                && tradeType.name().equals(existing.getTradeType())
                && existing.getQuantity().compareTo(quantity) == 0;
        if (!sameOrder) {
            throw new DuplicateClientOrderIdException(existing.getClientOrderId());
        }
        log.info("Idempotent replay of trade id={} for clientOrderId={}", existing.getId(), existing.getClientOrderId());
        return toResponse(existing);
    }

}