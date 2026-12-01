package com.bank.service;

import com.bank.config.DataSourceConfig;
import com.bank.dto.AccountReconciliation;
import com.bank.dto.ReconciliationReport;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class ReconciliationService {

    public AccountReconciliation reconcileAccount(String accountId, BigDecimal openingBalance) throws SQLException {
        if (openingBalance == null) {
            throw new IllegalArgumentException("Opening balance is required");
        }

        String accountSql = "SELECT balance FROM account WHERE account_id = ?";
        String ledgerSql = """
                SELECT
                    COALESCE(SUM(CASE
                        WHEN status = 'SUCCESS' AND dest_account = ? AND type IN ('DEPOSIT', 'TRANSFER')
                        THEN amount ELSE 0 END), 0) AS total_credits,
                    COALESCE(SUM(CASE
                        WHEN status = 'SUCCESS' AND source_account = ? AND type IN ('WITHDRAWAL', 'TRANSFER')
                        THEN amount ELSE 0 END), 0) AS total_debits
                FROM "transaction"
                WHERE source_account = ? OR dest_account = ?
                """;

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setReadOnly(true);

            BigDecimal actualBalance;
            try (PreparedStatement psAcc = conn.prepareStatement(accountSql)) {
                psAcc.setString(1, accountId);
                try (ResultSet rs = psAcc.executeQuery()) {
                    if (!rs.next()) {
                        throw new IllegalArgumentException("Account not found: " + accountId);
                    }
                    actualBalance = rs.getBigDecimal("balance");
                }
            }

            BigDecimal totalCredits = BigDecimal.ZERO;
            BigDecimal totalDebits = BigDecimal.ZERO;

            try (PreparedStatement psLedger = conn.prepareStatement(ledgerSql)) {
                psLedger.setString(1, accountId);
                psLedger.setString(2, accountId);
                psLedger.setString(3, accountId);
                psLedger.setString(4, accountId);

                try (ResultSet rs = psLedger.executeQuery()) {
                    if (rs.next()) {
                        totalCredits = rs.getBigDecimal("total_credits");
                        totalDebits = rs.getBigDecimal("total_debits");
                    }
                }
            }

            BigDecimal expectedBalance = openingBalance.add(totalCredits).subtract(totalDebits);
            BigDecimal discrepancy = actualBalance.subtract(expectedBalance);
            boolean matched = discrepancy.compareTo(BigDecimal.ZERO) == 0;

            return new AccountReconciliation(
                    accountId,
                    openingBalance,
                    totalCredits,
                    totalDebits,
                    expectedBalance,
                    actualBalance,
                    discrepancy,
                    matched
            );
        }
    }

    public ReconciliationReport runEndOfDayAudit() throws SQLException {
        String accountAuditSql = """
                SELECT
                    COUNT(*) AS total_accounts,
                    COUNT(CASE WHEN balance < 0 THEN 1 END) AS negative_accounts,
                    COALESCE(SUM(balance), 0) AS total_liquidity
                FROM account
                """;

        String txnAuditSql = """
                SELECT
                    COUNT(CASE WHEN status = 'SUCCESS' THEN 1 END) AS success_count,
                    COALESCE(SUM(CASE WHEN status = 'SUCCESS' AND type = 'DEPOSIT' THEN amount ELSE 0 END), 0) AS deposit_vol,
                    COALESCE(SUM(CASE WHEN status = 'SUCCESS' AND type = 'WITHDRAWAL' THEN amount ELSE 0 END), 0) AS withdrawal_vol,
                    COALESCE(SUM(CASE WHEN status = 'SUCCESS' AND type = 'TRANSFER' THEN amount ELSE 0 END), 0) AS transfer_vol
                FROM "transaction"
                """;

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setReadOnly(true);

            long totalAccounts = 0;
            long negativeAccounts = 0;
            BigDecimal totalLiquidity = BigDecimal.ZERO;

            try (PreparedStatement psAcc = conn.prepareStatement(accountAuditSql);
                 ResultSet rs = psAcc.executeQuery()) {
                if (rs.next()) {
                    totalAccounts = rs.getLong("total_accounts");
                    negativeAccounts = rs.getLong("negative_accounts");
                    totalLiquidity = rs.getBigDecimal("total_liquidity");
                }
            }

            long successCount = 0;
            BigDecimal depositVol = BigDecimal.ZERO;
            BigDecimal withdrawalVol = BigDecimal.ZERO;
            BigDecimal transferVol = BigDecimal.ZERO;

            try (PreparedStatement psTxn = conn.prepareStatement(txnAuditSql);
                 ResultSet rs = psTxn.executeQuery()) {
                if (rs.next()) {
                    successCount = rs.getLong("success_count");
                    depositVol = rs.getBigDecimal("deposit_vol");
                    withdrawalVol = rs.getBigDecimal("withdrawal_vol");
                    transferVol = rs.getBigDecimal("transfer_vol");
                }
            }

            boolean healthy = (negativeAccounts == 0) && (totalLiquidity.compareTo(BigDecimal.ZERO) >= 0);

            return new ReconciliationReport(
                    totalAccounts,
                    negativeAccounts,
                    totalLiquidity,
                    successCount,
                    depositVol,
                    withdrawalVol,
                    transferVol,
                    healthy
            );
        }
    }
}