package com.aquariux.technical.assessment.trade.service.impl;

import com.aquariux.technical.assessment.trade.dto.internal.CryptoPairDto;
import com.aquariux.technical.assessment.trade.dto.request.TradeRequest;
import com.aquariux.technical.assessment.trade.dto.response.TradeResponse;
import com.aquariux.technical.assessment.trade.entity.CryptoPrice;
import com.aquariux.technical.assessment.trade.entity.Trade;
import com.aquariux.technical.assessment.trade.entity.UserWallet;
import com.aquariux.technical.assessment.trade.enums.TradeType;
import com.aquariux.technical.assessment.trade.exception.*;
import com.aquariux.technical.assessment.trade.mapper.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TradeServiceImplTest {

    private static final Long USER_ID = 1L;
    private static final Long BTC_ID = 1L;
    private static final Long USDT_ID = 3L;
    private static final Long PAIR_ID = 10L;
    private static final Long PRICE_ID = 500L;
    private static final LocalDateTime NOW = LocalDateTime.of(2025, 1, 16, 10, 5, 0);

    @Mock
    private TradeMapper tradeMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private CryptoPairMapper cryptoPairMapper;
    @Mock
    private CryptoPriceMapper cryptoPriceMapper;
    @Mock
    private UserWalletMapper userWalletMapper;

    private TradeServiceImpl tradeService;
    private CryptoPairDto btcUsdt;

    @BeforeEach
    void setUp() {
        tradeService = newService();

        btcUsdt = new CryptoPairDto();
        btcUsdt.setId(PAIR_ID);
        btcUsdt.setPairName("BTCUSDT");
        btcUsdt.setBaseSymbolId(BTC_ID);
        btcUsdt.setBaseSymbol("BTC");
        btcUsdt.setQuoteSymbolId(USDT_ID);
        btcUsdt.setQuoteSymbol("USDT");
    }

    private TradeServiceImpl newService() {
        return new TradeServiceImpl(tradeMapper, userMapper, cryptoPairMapper, cryptoPriceMapper,
                userWalletMapper);
    }

    private static TradeRequest request(TradeType type, String pairName, String quantity) {
        TradeRequest request = new TradeRequest();
        request.setUserId(USER_ID);
        request.setTradeType(type);
        request.setPairName(pairName);
        request.setQuantity(new BigDecimal(quantity));
        return request;
    }

    private static CryptoPrice quote(String bid, String ask, LocalDateTime createdAt) {
        CryptoPrice price = new CryptoPrice();
        price.setId(PRICE_ID);
        price.setCryptoPairId(PAIR_ID);
        price.setBidPrice(new BigDecimal(bid));
        price.setAskPrice(new BigDecimal(ask));
        price.setBidSource("BINANCE");
        price.setAskSource("HUOBI");
        price.setCreatedAt(createdAt);
        return price;
    }

    private void givenTradablePairAndUser() {
        when(cryptoPairMapper.findActiveByPairName("BTCUSDT")).thenReturn(btcUsdt);
        when(userMapper.lockById(USER_ID)).thenReturn(USER_ID);
    }

    private void givenQuote(String bid, String ask) {
        when(cryptoPriceMapper.findLatestByCryptoPairId(PAIR_ID)).thenReturn(quote(bid, ask, NOW.minusSeconds(5)));
    }

    private Trade capturedTrade() {
        ArgumentCaptor<Trade> captor = ArgumentCaptor.forClass(Trade.class);
        verify(tradeMapper).insertTrade(captor.capture());
        return captor.getValue();
    }

    @Test
    void executeTrade_Buy_ShouldPayAskPriceInQuoteAndReceiveBase() {
        givenTradablePairAndUser();
        givenQuote("45000.00", "45010.00");
        BigDecimal total = new BigDecimal("4501.00000000");
        BigDecimal quantity = new BigDecimal("0.1");
        when(userWalletMapper.debit(eq(USER_ID), eq(USDT_ID), eq(total), any(LocalDateTime.class))).thenReturn(1);
        when(userWalletMapper.credit(eq(USER_ID), eq(BTC_ID), eq(quantity), any(LocalDateTime.class))).thenReturn(1);

        LocalDateTime before = LocalDateTime.now();
        TradeResponse response = tradeService.executeTrade(request(TradeType.BUY, "BTCUSDT", "0.1"));
        LocalDateTime after = LocalDateTime.now();

        assertThat(response.getTradeType()).isEqualTo(TradeType.BUY);
        assertThat(response.getPairName()).isEqualTo("BTCUSDT");
        assertThat(response.getUserId()).isEqualTo(USER_ID);
        assertThat(response.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(response.getPrice()).isEqualByComparingTo("45010.00");
        assertThat(response.getTotalAmount()).isEqualByComparingTo("4501.00");
        assertThat(response.getTradeTime()).isBetween(before, after);

        Trade trade = capturedTrade();
        assertThat(trade.getTradeType()).isEqualTo("BUY");
        assertThat(trade.getCryptoPairId()).isEqualTo(PAIR_ID);
        assertThat(trade.getTotalAmount()).isEqualTo(total);
        verify(userWalletMapper, never()).insertWallet(any());
    }

    @Test
    void executeTrade_Sell_ShouldReceiveBidPriceInQuoteAndGiveUpBase() {
        givenTradablePairAndUser();
        givenQuote("45000.00", "45010.00");
        BigDecimal quantity = new BigDecimal("0.25");
        BigDecimal total = new BigDecimal("11250.00000000");
        when(userWalletMapper.debit(eq(USER_ID), eq(BTC_ID), eq(quantity), any(LocalDateTime.class))).thenReturn(1);
        when(userWalletMapper.credit(eq(USER_ID), eq(USDT_ID), eq(total), any(LocalDateTime.class))).thenReturn(1);

        TradeResponse response = tradeService.executeTrade(request(TradeType.SELL, "BTCUSDT", "0.25"));

        assertThat(response.getPrice()).isEqualByComparingTo("45000.00");
        assertThat(response.getTotalAmount()).isEqualByComparingTo("11250.00");
        assertThat(capturedTrade().getTradeType()).isEqualTo("SELL");
    }

    @Test
    void executeTrade_ShouldRoundTotalInPlatformsFavour() {
        // 0.00000003 * 3172.5 = 0.0000951750 -> BUY pays 0.00009518 (up), SELL receives 0.00009517 (down)
        givenTradablePairAndUser();
        givenQuote("3172.50", "3172.50");
        when(userWalletMapper.debit(anyLong(), anyLong(), any(), any())).thenReturn(1);
        when(userWalletMapper.credit(anyLong(), anyLong(), any(), any())).thenReturn(1);

        TradeResponse buy = tradeService.executeTrade(request(TradeType.BUY, "BTCUSDT", "0.00000003"));
        TradeResponse sell = tradeService.executeTrade(request(TradeType.SELL, "BTCUSDT", "0.00000003"));

        assertThat(buy.getTotalAmount()).isEqualTo(new BigDecimal("0.00009518"));
        assertThat(sell.getTotalAmount()).isEqualTo(new BigDecimal("0.00009517"));
    }

    @Test
    void executeTrade_WhenUserHasNoBaseWallet_ShouldCreateWalletOnFirstAcquisition() {
        givenTradablePairAndUser();
        givenQuote("45000.00", "45010.00");
        when(userWalletMapper.debit(anyLong(), anyLong(), any(), any())).thenReturn(1);
        when(userWalletMapper.credit(eq(USER_ID), eq(BTC_ID), eq(new BigDecimal("0.1")), any(LocalDateTime.class)))
                .thenReturn(0);

        tradeService.executeTrade(request(TradeType.BUY, "BTCUSDT", "0.1"));

        ArgumentCaptor<UserWallet> captor = ArgumentCaptor.forClass(UserWallet.class);
        verify(userWalletMapper).insertWallet(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(captor.getValue().getSymbolId()).isEqualTo(BTC_ID);
        assertThat(captor.getValue().getBalance()).isEqualByComparingTo("0.1");
    }

    @Test
    void executeTrade_WhenBalanceInsufficient_ShouldRejectWithoutRecordingTrade() {
        givenTradablePairAndUser();
        givenQuote("45000.00", "45010.00");
        when(userWalletMapper.debit(anyLong(), anyLong(), any(), any())).thenReturn(0);
        when(userWalletMapper.findBalance(USER_ID, USDT_ID)).thenReturn(new BigDecimal("100.00"));

        assertThatThrownBy(() -> tradeService.executeTrade(request(TradeType.BUY, "BTCUSDT", "1")))
                .isInstanceOf(InsufficientBalanceException.class)
                .hasMessageContaining("USDT")
                .satisfies(ex -> assertThat(((InsufficientBalanceException) ex).getProperties())
                        .containsEntry("available", new BigDecimal("100.00"))
                        .containsEntry("required", new BigDecimal("45010.00000000")));

        verify(userWalletMapper, never()).credit(anyLong(), anyLong(), any(), any());
        verify(tradeMapper, never()).insertTrade(any());
    }

    @Test
    void executeTrade_WhenSellingAssetNeverHeld_ShouldReportZeroAvailable() {
        givenTradablePairAndUser();
        givenQuote("45000.00", "45010.00");
        when(userWalletMapper.debit(anyLong(), anyLong(), any(), any())).thenReturn(0);
        when(userWalletMapper.findBalance(USER_ID, BTC_ID)).thenReturn(null);

        assertThatThrownBy(() -> tradeService.executeTrade(request(TradeType.SELL, "BTCUSDT", "0.5")))
                .isInstanceOf(InsufficientBalanceException.class)
                .satisfies(ex -> assertThat(((InsufficientBalanceException) ex).getProperties())
                        .containsEntry("symbol", "BTC")
                        .containsEntry("available", BigDecimal.ZERO));
    }

    @Test
    void executeTrade_ShouldNormalisePairName() {
        givenTradablePairAndUser();
        givenQuote("45000.00", "45010.00");
        when(userWalletMapper.debit(anyLong(), anyLong(), any(), any())).thenReturn(1);
        when(userWalletMapper.credit(anyLong(), anyLong(), any(), any())).thenReturn(1);

        TradeResponse response = tradeService.executeTrade(request(TradeType.BUY, " btcusdt ", "0.1"));

        assertThat(response.getPairName()).isEqualTo("BTCUSDT");
    }

    @Test
    void executeTrade_WhenPairUnsupported_ShouldReject() {
        when(cryptoPairMapper.findActiveByPairName("DOGEUSDT")).thenReturn(null);

        assertThatThrownBy(() -> tradeService.executeTrade(request(TradeType.BUY, "DOGEUSDT", "1")))
                .isInstanceOf(UnsupportedTradingPairException.class);

        verifyNoInteractions(userMapper, userWalletMapper, tradeMapper);
    }

    @Test
    void executeTrade_WhenUserUnknown_ShouldReject() {
        when(cryptoPairMapper.findActiveByPairName("BTCUSDT")).thenReturn(btcUsdt);
        when(userMapper.lockById(USER_ID)).thenReturn(null);

        assertThatThrownBy(() -> tradeService.executeTrade(request(TradeType.BUY, "BTCUSDT", "1")))
                .isInstanceOf(UserNotFoundException.class);

        verifyNoInteractions(userWalletMapper, tradeMapper);
    }

    @Test
    void executeTrade_WhenNoPrice_ShouldReject() {
        givenTradablePairAndUser();
        when(cryptoPriceMapper.findLatestByCryptoPairId(PAIR_ID)).thenReturn(null);

        assertThatThrownBy(() -> tradeService.executeTrade(request(TradeType.BUY, "BTCUSDT", "1")))
                .isInstanceOf(PriceUnavailableException.class);

        verifyNoInteractions(userWalletMapper);
    }

    @Test
    void executeTrade_WithOldPrice_ShouldExecuteAtLatestQuote() {
        givenTradablePairAndUser();
        when(cryptoPriceMapper.findLatestByCryptoPairId(PAIR_ID))
                .thenReturn(quote("45000.00", "45010.00", NOW.minusDays(1)));
        when(userWalletMapper.debit(anyLong(), anyLong(), any(), any())).thenReturn(1);
        when(userWalletMapper.credit(anyLong(), anyLong(), any(), any())).thenReturn(1);

        TradeResponse response = tradeService.executeTrade(request(TradeType.BUY, "BTCUSDT", "0.1"));

        assertThat(response.getPrice()).isEqualByComparingTo("45010.00");
    }

    @Test
    void executeTrade_WhenTotalRoundsToZero_ShouldReject() {
        givenTradablePairAndUser();
        givenQuote("0.5", "0.6");

        assertThatThrownBy(() -> tradeService.executeTrade(request(TradeType.SELL, "BTCUSDT", "0.00000001")))
                .isInstanceOf(InvalidTradeException.class);

        verifyNoInteractions(userWalletMapper);
    }

    @Test
    void executeTrade_WithKnownClientOrderId_ShouldReturnOriginalTradeWithoutReExecuting() {
        givenTradablePairAndUser();
        Trade existing = new Trade();
        existing.setId(42L);
        existing.setUserId(USER_ID);
        existing.setCryptoPairId(PAIR_ID);
        existing.setPairName("BTCUSDT");
        existing.setTradeType("BUY");
        existing.setQuantity(new BigDecimal("0.10000000"));
        existing.setPrice(new BigDecimal("45010.00000000"));
        existing.setTotalAmount(new BigDecimal("4501.00000000"));
        existing.setClientOrderId("order-1");
        when(tradeMapper.findByUserIdAndClientOrderId(USER_ID, "order-1")).thenReturn(existing);

        TradeRequest request = request(TradeType.BUY, "BTCUSDT", "0.1");
        request.setClientOrderId("order-1");
        TradeResponse response = tradeService.executeTrade(request);

        assertThat(response.getTradeId()).isEqualTo(42L);
        assertThat(response.getClientOrderId()).isEqualTo("order-1");
        verifyNoInteractions(cryptoPriceMapper, userWalletMapper);
        verify(tradeMapper, never()).insertTrade(any());
    }

    @Test
    void executeTrade_WithClientOrderIdReusedForDifferentOrder_ShouldConflict() {
        givenTradablePairAndUser();
        Trade existing = new Trade();
        existing.setId(42L);
        existing.setCryptoPairId(PAIR_ID);
        existing.setTradeType("BUY");
        existing.setQuantity(new BigDecimal("0.10000000"));
        existing.setClientOrderId("order-1");
        when(tradeMapper.findByUserIdAndClientOrderId(USER_ID, "order-1")).thenReturn(existing);

        TradeRequest request = request(TradeType.SELL, "BTCUSDT", "0.1");
        request.setClientOrderId("order-1");

        assertThatThrownBy(() -> tradeService.executeTrade(request))
                .isInstanceOf(DuplicateClientOrderIdException.class);
        verifyNoInteractions(userWalletMapper);
    }

    @Test
    void executeTrade_WithNewClientOrderId_ShouldExecuteAndStoreIt() {
        givenTradablePairAndUser();
        givenQuote("45000.00", "45010.00");
        when(tradeMapper.findByUserIdAndClientOrderId(USER_ID, "order-2")).thenReturn(null);
        when(userWalletMapper.debit(anyLong(), anyLong(), any(), any())).thenReturn(1);
        when(userWalletMapper.credit(anyLong(), anyLong(), any(), any())).thenReturn(1);

        TradeRequest request = request(TradeType.BUY, "BTCUSDT", "0.1");
        request.setClientOrderId("order-2");
        TradeResponse response = tradeService.executeTrade(request);

        assertThat(response.getClientOrderId()).isEqualTo("order-2");
        assertThat(capturedTrade().getClientOrderId()).isEqualTo("order-2");
    }


}
