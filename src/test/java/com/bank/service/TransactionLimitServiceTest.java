package com.bank.service;

import com.bank.dto.LimitCheckResult;
import com.bank.dto.TransactionRequest;
import com.bank.model.TransactionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransactionLimitServiceTest {

    private static AccountService accountService;
    private static BankingService bankingService;
    private static TransactionLimitService limitService;
    private static String tag;

    @BeforeAll
    static void setUp() {
        accountService = new AccountService();
        bankingService = new BankingService();
        limitService = new TransactionLimitService();
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @Test
    @DisplayName("1. Single ATM withdrawal exceeding 25,000 limit should be blocked")
    void testSingleTransactionLimitBlocked() throws Exception {
        String accId = "LIM-" + tag + "-01";
        accountService.openAccount(accId, "ATM Limit User", "atm." + tag.toLowerCase() + "@bank.in",
                "9876511111", new BigDecimal("100000.00"));

        LimitCheckResult result = limitService.evaluateDebitLimit(accId, "ATM", new BigDecimal("30000.00"));

        assertFalse(result.allowed());
        assertTrue(result.reason().contains("single-transaction limit"));
    }

    @Test
    @DisplayName("2. Cumulative UPI debits exceeding 100,000 daily cap should be blocked")
    void testDailyCumulativeLimitBlocked() throws Exception {
        String srcId = "LIM-" + tag + "-02";
        String dstId = "LIM-" + tag + "-03";

        accountService.openAccount(srcId, "UPI Sender", "upis." + tag.toLowerCase() + "@bank.in",
                "9876511112", new BigDecimal("200000.00"));
        accountService.openAccount(dstId, "UPI Receiver", "upir." + tag.toLowerCase() + "@bank.in",
                "9876511113", new BigDecimal("10000.00"));

        bankingService.processTransaction(new TransactionRequest(
                "TXN-" + tag + "-U1", TransactionType.TRANSFER, new BigDecimal("45000.00"), srcId, dstId, "UPI"
        ));
        bankingService.processTransaction(new TransactionRequest(
                "TXN-" + tag + "-U2", TransactionType.TRANSFER, new BigDecimal("45000.00"), srcId, dstId, "UPI"
        ));

        LimitCheckResult thirdAttempt = limitService.evaluateDebitLimit(srcId, "UPI", new BigDecimal("20000.00"));

        assertFalse(thirdAttempt.allowed());
        assertEquals(0, new BigDecimal("90000.00").compareTo(thirdAttempt.dailyUsed()));
        assertEquals(0, new BigDecimal("10000.00").compareTo(thirdAttempt.dailyRemaining()));
        assertTrue(thirdAttempt.reason().contains("daily debit limit"));
    }

    @Test
    @DisplayName("3. High-value WEB transfer within 200,000 single limit should be allowed")
    void testWebChannelHigherLimitAllowed() throws Exception {
        String accId = "LIM-" + tag + "-04";
        accountService.openAccount(accId, "Web Corporate User", "web." + tag.toLowerCase() + "@bank.in",
                "9876511114", new BigDecimal("300000.00"));

        LimitCheckResult result = limitService.evaluateDebitLimit(accId, "WEB", new BigDecimal("150000.00"));

        assertTrue(result.allowed());
        assertEquals(0, new BigDecimal("350000.00").compareTo(result.dailyRemaining()));
    }
}