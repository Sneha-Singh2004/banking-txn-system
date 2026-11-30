package com.bank.service;

import com.bank.dto.ReversalResult;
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

class ReversalServiceTest {

    private static AccountService accountService;
    private static BankingService bankingService;
    private static ReversalService reversalService;
    private static String tag;

    @BeforeAll
    static void setUp() {
        accountService = new AccountService();
        bankingService = new BankingService();
        reversalService = new ReversalService();
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @Test
    @DisplayName("1. Successful transfer reversal should restore exact balances and prevent double reversal")
    void testTransferReversalAndIdempotency() throws Exception {
        String sender = "REV-" + tag + "-01";
        String receiver = "REV-" + tag + "-02";
        String txnId = "TXN-" + tag + "-01";

        accountService.openAccount(sender, "Sender User", "s." + tag.toLowerCase() + "@bank.in",
                "9876522221", new BigDecimal("10000.00"));
        accountService.openAccount(receiver, "Receiver User", "r." + tag.toLowerCase() + "@bank.in",
                "9876522222", new BigDecimal("2000.00"));

        bankingService.processTransaction(new TransactionRequest(
                txnId, TransactionType.TRANSFER, new BigDecimal("1500.00"), sender, receiver, "UPI"
        ));

        ReversalResult firstReversal = reversalService.reverseTransfer(txnId, "Customer dispute refund");
        assertTrue(firstReversal.reversed());
        assertEquals("REV-" + txnId, firstReversal.reversalTransactionId());
        assertEquals(0, new BigDecimal("10000.00").compareTo(accountService.getAccountSummary(sender).balance()));
        assertEquals(0, new BigDecimal("2000.00").compareTo(accountService.getAccountSummary(receiver).balance()));

        ReversalResult duplicateReversal = reversalService.reverseTransfer(txnId, "Duplicate attempt");
        assertFalse(duplicateReversal.reversed());
        assertTrue(duplicateReversal.message().contains("already reversed"));
    }

    @Test
    @DisplayName("2. Reversal must fail if receiver has already spent the transferred funds")
    void testReversalFailsWhenReceiverHasInsufficientFunds() throws Exception {
        String sender = "REV-" + tag + "-03";
        String receiver = "REV-" + tag + "-04";
        String txnId = "TXN-" + tag + "-02";

        accountService.openAccount(sender, "Sender Two", "s2." + tag.toLowerCase() + "@bank.in",
                "9876522223", new BigDecimal("5000.00"));
        accountService.openAccount(receiver, "Receiver Two", "r2." + tag.toLowerCase() + "@bank.in",
                "9876522224", BigDecimal.ZERO);

        bankingService.processTransaction(new TransactionRequest(
                txnId, TransactionType.TRANSFER, new BigDecimal("1000.00"), sender, receiver, "UPI"
        ));
        bankingService.processTransaction(new TransactionRequest(
                "TXN-" + tag + "-SPEND", TransactionType.WITHDRAWAL, new BigDecimal("800.00"), receiver, null, "ATM"
        ));

        ReversalResult result = reversalService.reverseTransfer(txnId, "Merchant refund");
        assertFalse(result.reversed());
        assertTrue(result.message().contains("Insufficient balance"));
    }

    @Test
    @DisplayName("3. Non-transfer transactions such as DEPOSIT must not be reversed via transfer reversal")
    void testDepositCannotBeReversedAsTransfer() throws Exception {
        String accId = "REV-" + tag + "-05";
        String depTxnId = "TXN-" + tag + "-DEP";

        accountService.openAccount(accId, "Deposit User", "d." + tag.toLowerCase() + "@bank.in",
                "9876522225", new BigDecimal("1000.00"));
        bankingService.processTransaction(new TransactionRequest(
                depTxnId, TransactionType.DEPOSIT, new BigDecimal("500.00"), null, accId, "WEB"
        ));

        ReversalResult result = reversalService.reverseTransfer(depTxnId, "Invalid reversal");
        assertFalse(result.reversed());
        assertTrue(result.message().contains("Only TRANSFER"));
    }
}