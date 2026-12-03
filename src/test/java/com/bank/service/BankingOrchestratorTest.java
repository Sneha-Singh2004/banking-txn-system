package com.bank.service;

import com.bank.dto.OrchestratedTxnResponse;
import com.bank.dto.ReconciliationReport;
import com.bank.dto.ReversalResult;
import com.bank.dto.TransactionRequest;
import com.bank.model.TransactionStatus;
import com.bank.model.TransactionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankingOrchestratorTest {

    private static BankingOrchestrator orchestrator;
    private static String tag;

    @BeforeAll
    static void setUp() {
        orchestrator = new BankingOrchestrator();
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @Test
    @DisplayName("1. Orchestrator must block transactions exceeding channel limits before debiting balance")
    void testOrchestratorEnforcesChannelLimitBeforeDebit() throws Exception {
        String accId = "ORC-" + tag + "-01";
        orchestrator.openCustomerAccount(accId, "Orchestrator Limit User",
                "ol." + tag.toLowerCase() + "@bank.in", "9876544441", new BigDecimal("100000.00"));

        OrchestratedTxnResponse blocked = orchestrator.executeTransaction(new TransactionRequest(
                "TXN-" + tag + "-ATM1", TransactionType.WITHDRAWAL, new BigDecimal("30000.00"), accId, null, "ATM"
        ));

        assertEquals(TransactionStatus.REJECTED, blocked.status());
        assertTrue(blocked.blockedByLimit());
        assertEquals(0, new BigDecimal("100000.00").compareTo(orchestrator.getAccountDetails(accId).balance()));
    }

    @Test
    @DisplayName("2. Full lifecycle through orchestrator: open, transfer, reverse, export CSV, and audit")
    void testEndToEndBankingLifecycle(@TempDir Path tempDir) throws Exception {
        String sender = "ORC-" + tag + "-02";
        String receiver = "ORC-" + tag + "-03";
        String txnId = "TXN-" + tag + "-TRF1";

        orchestrator.openCustomerAccount(sender, "E2E Sender",
                "e2es." + tag.toLowerCase() + "@bank.in", "9876544442", new BigDecimal("20000.00"));
        orchestrator.openCustomerAccount(receiver, "E2E Receiver",
                "e2er." + tag.toLowerCase() + "@bank.in", "9876544443", new BigDecimal("5000.00"));

        OrchestratedTxnResponse transferRes = orchestrator.executeTransaction(new TransactionRequest(
                txnId, TransactionType.TRANSFER, new BigDecimal("4000.00"), sender, receiver, "UPI"
        ));
        assertEquals(TransactionStatus.SUCCESS, transferRes.status());
        assertFalse(transferRes.blockedByLimit());

        ReversalResult revRes = orchestrator.reverseTransaction(txnId, "E2E refund test");
        assertTrue(revRes.reversed());

        Path csvFile = tempDir.resolve("e2e_statement.csv");
        orchestrator.exportStatementCsv(sender, 10, csvFile);
        assertTrue(Files.exists(csvFile));

        ReconciliationReport audit = orchestrator.runEndOfDayAudit();
        assertTrue(audit.healthy());
    }
}