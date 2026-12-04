package com.bank.service;

import com.bank.dto.AccountReconciliation;
import com.bank.dto.InterestBatchReport;
import com.bank.model.AccountStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InterestAccrualServiceTest {

    private static AccountService accountService;
    private static InterestAccrualService interestService;
    private static ReconciliationService reconciliationService;
    private static String tag;

    @BeforeAll
    static void setUp() {
        accountService = new AccountService();
        interestService = new InterestAccrualService();
        reconciliationService = new ReconciliationService();
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @Test
    @DisplayName("1. Active account must receive exact monthly interest and remain ledger-reconciled")
    void testMonthlyInterestCreditAndReconciliation() throws Exception {
        String accId = "INT-" + tag + "-01";
        BigDecimal opening = new BigDecimal("12000.00");
        YearMonth cycle = YearMonth.of(2026, 12);

        accountService.openAccount(accId, "Interest Saver", "int." + tag.toLowerCase() + "@bank.in",
                "9876555551", opening);

        InterestBatchReport report = interestService.applyMonthlyInterest(cycle, new BigDecimal("6.00"));
        assertTrue(report.creditedAccounts() >= 1);

        // 12000 * 6% / 12 = 60.00
        BigDecimal expectedBalance = new BigDecimal("12060.00");
        assertEquals(0, expectedBalance.compareTo(accountService.getAccountSummary(accId).balance()));

        AccountReconciliation rec = reconciliationService.reconcileAccount(accId, opening);
        assertTrue(rec.matched());
    }

    @Test
    @DisplayName("2. Running interest batch twice for same billing month must not double-credit accounts")
    void testMonthlyInterestIdempotency() throws Exception {
        String accId = "INT-" + tag + "-02";
        YearMonth cycle = YearMonth.of(2026, 11);

        accountService.openAccount(accId, "Idempotent Saver", "idem." + tag.toLowerCase() + "@bank.in",
                "9876555552", new BigDecimal("24000.00"));

        interestService.applyMonthlyInterest(cycle, new BigDecimal("6.00"));
        BigDecimal balanceAfterFirstRun = accountService.getAccountSummary(accId).balance();

        InterestBatchReport secondRun = interestService.applyMonthlyInterest(cycle, new BigDecimal("6.00"));
        BigDecimal balanceAfterSecondRun = accountService.getAccountSummary(accId).balance();

        assertEquals(0, balanceAfterFirstRun.compareTo(balanceAfterSecondRun));
        assertTrue(secondRun.skippedAccounts() >= 1);
    }

    @Test
    @DisplayName("3. Blocked accounts must be excluded from monthly interest payouts")
    void testBlockedAccountReceivesNoInterest() throws Exception {
        String accId = "INT-" + tag + "-03";
        YearMonth cycle = YearMonth.of(2026, 10);

        accountService.openAccount(accId, "Blocked Saver", "blk." + tag.toLowerCase() + "@bank.in",
                "9876555553", new BigDecimal("10000.00"));
        accountService.updateAccountStatus(accId, AccountStatus.BLOCKED);

        interestService.applyMonthlyInterest(cycle, new BigDecimal("6.00"));

        assertEquals(0, new BigDecimal("10000.00").compareTo(accountService.getAccountSummary(accId).balance()));
    }
}