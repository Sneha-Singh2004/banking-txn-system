package com.bank.service;

import com.bank.dto.FraudAssessment;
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

class FraudDetectionServiceTest {

    private static AccountService accountService;
    private static BankingService bankingService;
    private static FraudDetectionService fraudService;
    private static String tag;

    @BeforeAll
    static void setUp() {
        accountService = new AccountService();
        bankingService = new BankingService();
        fraudService = new FraudDetectionService();
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @Test
    @DisplayName("1. Normal single small transfer should be classified as LOW risk and not flagged")
    void testNormalLowRiskTransaction() throws Exception {
        String accId = "FRD-" + tag + "-01";
        accountService.openAccount(accId, "Normal User", "norm." + tag.toLowerCase() + "@bank.in",
                "9876566661", new BigDecimal("50000.00"));

        FraudAssessment assessment = fraudService.evaluateTransactionRisk(
                "TXN-" + tag + "-N1", accId, new BigDecimal("1500.00"), "UPI"
        );

        assertEquals("LOW", assessment.riskLevel());
        assertFalse(assessment.flagged());
        assertEquals(0, assessment.riskScore());
    }

    @Test
    @DisplayName("2. High-value single transfer exceeding 75,000 should be flagged as HIGH risk")
    void testHighValueAnomalyFlagged() throws Exception {
        String accId = "FRD-" + tag + "-02";
        accountService.openAccount(accId, "High Value User", "hv." + tag.toLowerCase() + "@bank.in",
                "9876566662", new BigDecimal("200000.00"));

        FraudAssessment assessment = fraudService.evaluateTransactionRisk(
                "TXN-" + tag + "-HV1", accId, new BigDecimal("95000.00"), "WEB"
        );

        assertEquals("HIGH", assessment.riskLevel());
        assertTrue(assessment.flagged());
        assertTrue(assessment.riskScore() >= 70);
    }

    @Test
    @DisplayName("3. Rapid burst of transfers within 10 minutes must trigger velocity fraud alert")
    void testVelocityBurstFlagged() throws Exception {
        String srcId = "FRD-" + tag + "-03";
        String dstId = "FRD-" + tag + "-04";

        accountService.openAccount(srcId, "Burst Sender", "bs." + tag.toLowerCase() + "@bank.in",
                "9876566663", new BigDecimal("200000.00"));
        accountService.openAccount(dstId, "Burst Receiver", "br." + tag.toLowerCase() + "@bank.in",
                "9876566664", new BigDecimal("5000.00"));

        for (int i = 1; i <= 3; i++) {
            bankingService.processTransaction(new TransactionRequest(
                    "TXN-" + tag + "-B" + i, TransactionType.TRANSFER,
                    new BigDecimal("25000.00"), srcId, dstId, "UPI"
            ));
        }

        FraudAssessment fourthAttempt = fraudService.evaluateTransactionRisk(
                "TXN-" + tag + "-B4", srcId, new BigDecimal("20000.00"), "UPI"
        );

        assertEquals("HIGH", fourthAttempt.riskLevel());
        assertTrue(fourthAttempt.flagged());
        assertTrue(fourthAttempt.triggeredRules().stream().anyMatch(r -> r.contains("VELOCITY_BURST")));
    }
}