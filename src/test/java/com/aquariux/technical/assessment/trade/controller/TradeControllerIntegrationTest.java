package com.aquariux.technical.assessment.trade.controller;

import com.aquariux.technical.assessment.trade.dto.request.TradeRequest;
import com.aquariux.technical.assessment.trade.enums.TradeType;
import com.aquariux.technical.assessment.trade.exception.InsufficientBalanceException;
import com.aquariux.technical.assessment.trade.service.TradeServiceInterface;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests against the real Flyway schema and seed data in H2.
 *
 * <p>Before the tests run, a fresh quote is inserted for each pair so that trades execute at known prices:
 * BTCUSDT bid 50000.00 / ask 50010.00, ETHUSDT bid 3000.00 / ask 3001.00.
 * The application context (and so the database) is shared, so every test uses its own seeded user.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TradeControllerIntegrationTest {

    private static final long BTC = 1L;
    private static final long ETH = 2L;
    private static final long USDT = 3L;
    private static final long BTCUSDT = 1L;
    private static final long ETHUSDT = 2L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TradeServiceInterface tradeService;

    @BeforeAll
    void insertLatestQuotes() {
        String sql = """
                INSERT INTO crypto_prices (crypto_pair_id, bid_price, ask_price, bid_source, ask_source, created_at)
                VALUES (?, ?, ?, 'BINANCE', 'HUOBI', CURRENT_TIMESTAMP)
                """;
        jdbcTemplate.update(sql, BTCUSDT, new BigDecimal("50000.00"), new BigDecimal("50010.00"));
        jdbcTemplate.update(sql, ETHUSDT, new BigDecimal("3000.00"), new BigDecimal("3001.00"));
    }

    private ResultActions execute(String json) throws Exception {
        return mockMvc.perform(post("/api/trades/execute").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions execute(long userId, TradeType type, String pair, String quantity, String clientOrderId) throws Exception {
        String clientOrderIdJson = clientOrderId == null ? "" : ", \"clientOrderId\": \"" + clientOrderId + "\"";
        return execute("""
                {"userId": %d, "tradeType": "%s", "pairName": "%s", "quantity": %s%s}
                """.formatted(userId, type, pair, quantity, clientOrderIdJson));
    }

    private BigDecimal balance(long userId, long symbolId) {
        List<BigDecimal> balances = jdbcTemplate.queryForList(
                "SELECT balance FROM user_wallets WHERE user_id = ? AND symbol_id = ?", BigDecimal.class, userId, symbolId);
        return balances.isEmpty() ? null : balances.get(0);
    }

    private int tradeCount(long userId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM trades WHERE user_id = ?", Integer.class, userId);
    }

    @Test
    void latestPrices_ShouldReturnMostRecentQuotePerPair() throws Exception {
        mockMvc.perform(get("/api/prices/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].pairName").value("BTCUSDT"))
                .andExpect(jsonPath("$[0].bidPrice").value(50000.00))
                .andExpect(jsonPath("$[0].askPrice").value(50010.00))
                .andExpect(jsonPath("$[0].bidSource").value("BINANCE"))
                .andExpect(jsonPath("$[0].askSource").value("HUOBI"))
                .andExpect(jsonPath("$[1].pairName").value("ETHUSDT"))
                .andExpect(jsonPath("$[1].bidPrice").value(3000.00))
                .andExpect(jsonPath("$[1].askPrice").value(3001.00));
    }

    @Test
    void buy_ShouldDebitQuoteAtAskCreateBaseWalletAndRecordTrade() throws Exception {
        // user1 holds 10,000 USDT and no BTC
        assertThat(balance(1, BTC)).isNull();
        int tradesBefore = tradeCount(1);

        execute(1, TradeType.BUY, " btcusdt ", "0.1", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tradeId").isNumber())
                .andExpect(jsonPath("$.userId").value(1))
                .andExpect(jsonPath("$.pairName").value("BTCUSDT"))
                .andExpect(jsonPath("$.tradeType").value("BUY"))
                .andExpect(jsonPath("$.quantity").value(0.1))
                .andExpect(jsonPath("$.price").value(50010.00))
                .andExpect(jsonPath("$.totalAmount").value(5001.00))
                .andExpect(jsonPath("$.tradeTime").exists())
                .andExpect(jsonPath("$.clientOrderId").doesNotExist());

        assertThat(balance(1, USDT)).isEqualByComparingTo("4999");
        assertThat(balance(1, BTC)).isEqualByComparingTo("0.1");
        assertThat(tradeCount(1)).isEqualTo(tradesBefore + 1);

        mockMvc.perform(get("/api/wallets/user/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].symbol").value("BTC"))
                .andExpect(jsonPath("$[0].balance").value(0.1))
                .andExpect(jsonPath("$[1].symbol").value("USDT"))
                .andExpect(jsonPath("$[1].balance").value(4999));
    }

    @Test
    void sell_ShouldDebitBaseAndCreditQuoteAtBid() throws Exception {
        // user4 holds 15,000 USDT and 5 ETH
        execute(4, TradeType.SELL, "ETHUSDT", "2", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tradeType").value("SELL"))
                .andExpect(jsonPath("$.price").value(3000.00))
                .andExpect(jsonPath("$.totalAmount").value(6000.00));

        assertThat(balance(4, ETH)).isEqualByComparingTo("3");
        assertThat(balance(4, USDT)).isEqualByComparingTo("21000");
    }

    @Test
    void buy_WithInsufficientQuoteBalance_ShouldReturn422AndChangeNothing() throws Exception {
        // user2 holds 25,000 USDT; 1 BTC costs 50,010
        int tradesBefore = tradeCount(2);

        execute(2, TradeType.BUY, "BTCUSDT", "1", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.symbol").value("USDT"))
                .andExpect(jsonPath("$.required").value(50010.00))
                .andExpect(jsonPath("$.available").value(25000));

        assertThat(balance(2, USDT)).isEqualByComparingTo("25000");
        assertThat(balance(2, BTC)).isNull();
        assertThat(tradeCount(2)).isEqualTo(tradesBefore);
    }

    @Test
    void sell_MoreThanHeld_ShouldReturn422AndChangeNothing() throws Exception {
        // user9 holds 15 ETH
        int tradesBefore = tradeCount(9);

        execute(9, TradeType.SELL, "ETHUSDT", "16", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.symbol").value("ETH"))
                .andExpect(jsonPath("$.required").value(16))
                .andExpect(jsonPath("$.available").value(15));

        assertThat(balance(9, ETH)).isEqualByComparingTo("15");
        assertThat(tradeCount(9)).isEqualTo(tradesBefore);
    }

    @Test
    void sell_OfAssetNeverHeld_ShouldReturn422WithZeroAvailable() throws Exception {
        // user3 holds only USDT
        execute(3, TradeType.SELL, "BTCUSDT", "0.01", null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"))
                .andExpect(jsonPath("$.symbol").value("BTC"))
                .andExpect(jsonPath("$.available").value(0));
    }

    @Test
    void retryWithSameClientOrderId_ShouldExecuteOnlyOnce() throws Exception {
        // user5 holds 30,000 USDT and 10 ETH
        String first = execute(5, TradeType.BUY, "ETHUSDT", "1", "retry-test-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientOrderId").value("retry-test-1"))
                .andReturn().getResponse().getContentAsString();
        String retry = execute(5, TradeType.BUY, "ETHUSDT", "1.0", "retry-test-1")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JsonNode firstJson = objectMapper.readTree(first);
        JsonNode retryJson = objectMapper.readTree(retry);
        assertThat(retryJson.get("tradeId")).isEqualTo(firstJson.get("tradeId"));
        assertThat(balance(5, USDT)).isEqualByComparingTo("26999");
        assertThat(balance(5, ETH)).isEqualByComparingTo("11");

        execute(5, TradeType.BUY, "ETHUSDT", "2", "retry-test-1")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_CLIENT_ORDER_ID"));
        assertThat(balance(5, USDT)).isEqualByComparingTo("26999");
        assertThat(balance(5, ETH)).isEqualByComparingTo("11");
    }

    @Test
    void unsupportedPair_ShouldReturn400() throws Exception {
        execute(1, TradeType.BUY, "DOGEUSDT", "1", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_TRADING_PAIR"));
    }

    @Test
    void unknownUser_ShouldReturn404() throws Exception {
        execute(999, TradeType.BUY, "BTCUSDT", "0.1", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("USER_NOT_FOUND"));
    }

    @Test
    void unreadableBody_ShouldReturn400() throws Exception {
        execute("{\"userId\": 1, \"tradeType\": \"HOLD\", \"pairName\": \"BTCUSDT\", \"quantity\": 1}")
                .andExpect(status().isBadRequest());

        execute("{not json")
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentBuysForSameUser_ShouldNeverOverdraw() throws Exception {
        // user8 holds 45,000 USDT and 1 BTC; each 0.1 BTC buy costs 5,001 so exactly 8 of 20 can be filled.
        // The user already holds BTC, so every fill credits the existing wallet row.
        int attempts = 20;
        int tradesBefore = tradeCount(8);
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        try {
            for (int i = 0; i < attempts; i++) {
                Callable<Boolean> task = () -> {
                    TradeRequest request = new TradeRequest();
                    request.setUserId(8L);
                    request.setTradeType(TradeType.BUY);
                    request.setPairName("BTCUSDT");
                    request.setQuantity(new BigDecimal("0.1"));
                    start.await();
                    try {
                        tradeService.executeTrade(request);
                        return true;
                    } catch (InsufficientBalanceException e) {
                        return false;
                    }
                };
                results.add(pool.submit(task));
            }
            start.countDown();

            int filled = 0;
            for (Future<Boolean> result : results) {
                if (result.get(60, TimeUnit.SECONDS)) {
                    filled++;
                }
            }

            assertThat(filled).isEqualTo(8);
            assertThat(balance(8, USDT)).isEqualByComparingTo("4992");
            assertThat(balance(8, BTC)).isEqualByComparingTo("1.8");
            assertThat(tradeCount(8)).isEqualTo(tradesBefore + 8);
        } finally {
            pool.shutdownNow();
        }
    }
}
