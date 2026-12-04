package com.bank.service;

import com.bank.config.DataSourceConfig;
import com.bank.dto.InterestBatchReport;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

public class InterestAccrualService {

    private static final BigDecimal MONTHS_IN_YEAR = new BigDecimal("1200");

    public InterestBatchReport applyMonthlyInterest(YearMonth billingCycle, BigDecimal annualRatePercent)
            throws SQLException {
        if (billingCycle == null) {
            throw new IllegalArgumentException("Billing cycle is required");
        }
        if (annualRatePercent == null || annualRatePercent.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Annual interest rate must be positive");
        }

        List<String> activeAccountIds = fetchActivePositiveAccounts();
        String cycleCode = String.format("%d%02d", billingCycle.getYear(), billingCycle.getMonthValue());

        int creditedCount = 0;
        int skippedCount = 0;
        BigDecimal totalInterest = BigDecimal.ZERO;

        for (String accountId : activeAccountIds) {
            BigDecimal credited = creditAccountInterest(accountId, cycleCode, billingCycle, annualRatePercent);
            if (credited != null) {
                creditedCount++;
                totalInterest = totalInterest.add(credited);
            } else {
                skippedCount++;
            }
        }

        return new InterestBatchReport(
                billingCycle,
                annualRatePercent,
                creditedCount,
                skippedCount,
                totalInterest
        );
    }

    private List<String> fetchActivePositiveAccounts() throws SQLException {
        String sql = "SELECT account_id FROM account WHERE status = 'ACTIVE' AND balance > 0 ORDER BY account_id";
        List<String> ids = new ArrayList<>();

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setReadOnly(true);
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getString("account_id"));
                }
            }
        }
        return ids;
    }

    private BigDecimal creditAccountInterest(String accountId, String cycleCode,
                                             YearMonth billingCycle, BigDecimal annualRatePercent)
            throws SQLException {

        String txnId = "INT-" + cycleCode + "-" + accountId;
        if (txnId.length() > 40) {
            txnId = txnId.substring(0, 40);
        }

        String checkDuplicateSql = "SELECT 1 FROM \"transaction\" WHERE transaction_id = ?";
        String lockSql = "SELECT balance, status FROM account WHERE account_id = ? FOR UPDATE";
        String updateBalanceSql = "UPDATE account SET balance = balance + ?, version = version + 1 WHERE account_id = ?";
        String insertTxnSql = """
                INSERT INTO "transaction"
                (transaction_id, type, amount, source_account, dest_account, channel, status, reason)
                VALUES (?, 'DEPOSIT', ?, NULL, ?, 'INTEREST', 'SUCCESS', ?)
                """;

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement psDup = conn.prepareStatement(checkDuplicateSql)) {
                    psDup.setString(1, txnId);
                    try (ResultSet rs = psDup.executeQuery()) {
                        if (rs.next()) {
                            conn.rollback();
                            return null;
                        }
                    }
                }

                BigDecimal balance;
                String status;
                try (PreparedStatement psLock = conn.prepareStatement(lockSql)) {
                    psLock.setString(1, accountId);
                    try (ResultSet rs = psLock.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return null;
                        }
                        balance = rs.getBigDecimal("balance");
                        status = rs.getString("status");
                    }
                }

                if (!"ACTIVE".equals(status) || balance.compareTo(BigDecimal.ZERO) <= 0) {
                    conn.rollback();
                    return null;
                }

                BigDecimal monthlyInterest = balance.multiply(annualRatePercent)
                        .divide(MONTHS_IN_YEAR, 2, RoundingMode.HALF_UP);

                if (monthlyInterest.compareTo(BigDecimal.ZERO) <= 0) {
                    conn.rollback();
                    return null;
                }

                try (PreparedStatement psUpd = conn.prepareStatement(updateBalanceSql)) {
                    psUpd.setBigDecimal(1, monthlyInterest);
                    psUpd.setString(2, accountId);
                    psUpd.executeUpdate();
                }

                try (PreparedStatement psIns = conn.prepareStatement(insertTxnSql)) {
                    psIns.setString(1, txnId);
                    psIns.setBigDecimal(2, monthlyInterest);
                    psIns.setString(3, accountId);
                    psIns.setString(4, "Monthly interest credit for " + billingCycle);
                    psIns.executeUpdate();
                }

                conn.commit();
                return monthlyInterest;
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }
}