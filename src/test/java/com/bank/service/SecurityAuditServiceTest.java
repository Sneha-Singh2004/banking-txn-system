package com.bank.service;

import com.bank.dto.AuditLogEntry;
import com.bank.dto.OrchestratedTxnResponse;
import com.bank.dto.TransactionRequest;
import com.bank.model.TransactionStatus;
import com.bank.model.TransactionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityAuditServiceTest {

    private static BankingOrchestrator orchestrator;
    private static SecurityAuditService securityAuditService;
    private static String tag;

    @BeforeAll
    static void setUp() {
        orchestrator = new BankingOrchestrator();
        securityAuditService = new SecurityAuditService();
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @Test
    @DisplayName("1. Orchestrator must block high-risk fraud transfer and record it in security audit logs")
    void testOrchestratorBlocksFraudAndLogsAlert() throws Exception {
        String sender = "SEC-" + tag + "-01";
        String receiver = "SEC-" + tag + "-02";
        String highRiskTxnId = "TXN-" + tag + "-FRD";

        orchestrator.openCustomerAccount(sender, "Security Sender",
                "secs." + tag.toLowerCase() + "@bank.in", "9876577771", new BigDecimal("250000.00"));
        orchestrator.openCustomerAccount(receiver, "Security Receiver",
                "secr." + tag.toLowerCase() + "@bank.in", "9876577772", new BigDecimal("1000.00"));

        OrchestratedTxnResponse response = orchestrator.executeTransaction(new TransactionRequest(
                highRiskTxnId, TransactionType.TRANSFER, new BigDecimal("95000.00"), sender, receiver, "WEB"
        ));

        assertEquals(TransactionStatus.REJECTED, response.status());
        assertFalse(response.blockedByLimit());
        assertTrue(response.message().contains("Blocked by fraud guardrail"));
        assertEquals(0, new BigDecimal("250000.00").compareTo(orchestrator.getAccountDetails(sender).balance()));

        List<AuditLogEntry> alerts = orchestrator.getRecentFraudAlerts(5);
        assertFalse(alerts.isEmpty());
        assertTrue(alerts.stream().anyMatch(a -> highRiskTxnId.equals(a.transactionId())));
        assertTrue(securityAuditService.countTotalFraudAlerts() >= 1);
    }
}