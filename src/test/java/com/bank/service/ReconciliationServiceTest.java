package com.bank.service;

import com.bank.dto.AccountReconciliation;
import com.bank.dto.ReconciliationReport;
import com.bank.dto.TransactionRequest;
import com.bank.model.TransactionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReconciliationServiceTest {

    private static AccountService accountService;
    private static BankingService bankingService;
    private static ReversalService reversalService;
    private static ReconciliationService reconciliationService;
    private static String tag;

    @BeforeAll
    static void setUp() {
        accountService = new AccountService();
        bankingService = new BankingService();
        reversalService = new ReversalService();
        reconciliationService = new ReconciliationService();
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @Test
    @DisplayName("1. Account reconciliation must match opening balance plus credits minus debits")
    void testSingleAccountLedgerReconciliation() throws Exception {
        String accA = "REC-" + tag + "-01";
        String accB = "REC-" + tag + "-02";
        BigDecimal openingA = new BigDecimal("10000.00");

        accountService.openAccount(accA, "Audit User A", "a." + tag.toLowerCase() + "@bank.in",
                "9876533331", openingA);
        accountService.openAccount(accB, "Audit User B", "b." + tag.toLowerCase() + "@bank.in",
                "9876533332", new BigDecimal("2000.00"));

        bankingService.processTransaction(new TransactionRequest(
                "TXN-" + tag + "-D1", TransactionType.DEPOSIT, new BigDecimal("2500.00"), null, accA, "WEB"
        ));
        bankingService.processTransaction(new TransactionRequest(
                "TXN-" + tag + "-W1", TransactionType.WITHDRAWAL, new BigDecimal("1000.00"), accA, null, "ATM"
        ));
        bankingService.processTransaction(new TransactionRequest(
                "TXN-" + tag + "-T1", TransactionType.TRANSFER, new BigDecimal("1500.00"), accA, accB, "UPI"
        ));

        AccountReconciliation rec = reconciliationService.reconcileAccount(accA, openingA);

        assertTrue(rec.matched());
        assertEquals(0, BigDecimal.ZERO.compareTo(rec.discrepancy()));
        assertEquals(0, new BigDecimal("10000.00").compareTo(rec.actualBalance()));
    }

    @Test
    @DisplayName("2. Reconciled account must remain balanced even after a transfer reversal")
    void testReconciliationAfterTransferReversal() throws Exception {
        String sender = "REC-" + tag + "-03";
        String receiver = "REC-" + tag + "-04";
        BigDecimal openingSender = new BigDecimal("8000.00");
        String txnId = "TXN-" + tag + "-REV1";

        accountService.openAccount(sender, "Rev Audit Sender", "rs." + tag.toLowerCase() + "@bank.in",
                "9876533333", openingSender);
        accountService.openAccount(receiver, "Rev Audit Receiver", "rr." + tag.toLowerCase() + "@bank.in",
                "9876533334", new BigDecimal("1000.00"));

        bankingService.processTransaction(new TransactionRequest(
                txnId, TransactionType.TRANSFER, new BigDecimal("3000.00"), sender, receiver, "UPI"
        ));
        reversalService.reverseTransfer(txnId, "EOD reversal audit test");

        AccountReconciliation rec = reconciliationService.reconcileAccount(sender, openingSender);

        assertTrue(rec.matched());
        assertEquals(0, new BigDecimal("3000.00").compareTo(rec.totalCredits()));
        assertEquals(0, new BigDecimal("3000.00").compareTo(rec.totalDebits()));
        assertEquals(0, openingSender.compareTo(rec.actualBalance()));
    }

    @Test
    @DisplayName("3. End-of-Day system audit must confirm zero negative balances and positive liquidity")
    void testEndOfDaySystemAudit() throws Exception {
        ReconciliationReport report = reconciliationService.runEndOfDayAudit();

        assertTrue(report.healthy());
        assertEquals(0, report.negativeBalanceAccounts());
        assertTrue(report.totalAccounts() > 0);
        assertTrue(report.totalSuccessTransactions() > 0);
        assertTrue(report.totalSystemLiquidity().compareTo(BigDecimal.ZERO) > 0);
    }
}