package com.bank.service;

import com.bank.config.DataSourceConfig;
import com.bank.dto.FraudAssessment;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class FraudDetectionService {

    private static final BigDecimal HIGH_AMOUNT_THRESHOLD = new BigDecimal("75000.00");
    private static final BigDecimal BURST_VOLUME_THRESHOLD = new BigDecimal("90000.00");

    public FraudAssessment evaluateTransactionRisk(String transactionId, String accountId,
                                                   BigDecimal amount, String channel) throws SQLException {
        if (accountId == null || accountId.isBlank()) {
            return new FraudAssessment("SYSTEM", 0, "LOW", false, List.of());
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be positive for fraud evaluation");
        }

        long startNs = System.nanoTime();
        String windowSql = """
                SELECT
                    COUNT(*) AS recent_txn_count,
                    COALESCE(SUM(amount), 0) AS recent_debit_sum
                FROM "transaction"
                WHERE source_account = ?
                  AND type IN ('WITHDRAWAL', 'TRANSFER')
                  AND created_at >= ?
                """;

        int recentCount = 0;
        BigDecimal recentVolume = BigDecimal.ZERO;
        Timestamp tenMinutesAgo = Timestamp.from(Instant.now().minus(10, ChronoUnit.MINUTES));

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setReadOnly(true);
            try (PreparedStatement ps = conn.prepareStatement(windowSql)) {
                ps.setString(1, accountId);
                ps.setTimestamp(2, tenMinutesAgo);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        recentCount = rs.getInt("recent_txn_count");
                        recentVolume = rs.getBigDecimal("recent_debit_sum");
                    }
                }
            }
        }

        int score = 0;
        List<String> rules = new ArrayList<>();

        if (recentCount >= 3) {
            score += 45;
            rules.add("VELOCITY_BURST: " + recentCount + " debits in last 10 minutes");
        }

        if (amount.compareTo(HIGH_AMOUNT_THRESHOLD) >= 0) {
            score += 40;
            rules.add("HIGH_VALUE_TXN: amount >= " + HIGH_AMOUNT_THRESHOLD);
        }

        if (recentVolume.add(amount).compareTo(BURST_VOLUME_THRESHOLD) >= 0) {
            score += 30;
            rules.add("CUMULATIVE_10M_VOLUME: exceeded " + BURST_VOLUME_THRESHOLD);
        }

        score = Math.min(100, score);
        String riskLevel;
        boolean flagged;

        if (score >= 70) {
            riskLevel = "HIGH";
            flagged = true;
        } else if (score >= 40) {
            riskLevel = "MEDIUM";
            flagged = false;
        } else {
            riskLevel = "LOW";
            flagged = false;
        }

        if (flagged) {
            int durationMs = (int) ((System.nanoTime() - startNs) / 1_000_000L);
            logFraudAlert(transactionId, accountId, amount, score, channel, rules, durationMs);
        }

        return new FraudAssessment(accountId, score, riskLevel, flagged, List.copyOf(rules));
    }

    private void logFraudAlert(String transactionId, String accountId, BigDecimal amount, int score,
                               String channel, List<String> rules, int durationMs) throws SQLException {
        String insertRejectedTxnSql = """
                INSERT INTO "transaction"
                (transaction_id, type, amount, source_account, dest_account, channel, status, reason)
                VALUES (?, 'WITHDRAWAL', ?, ?, NULL, ?, 'REJECTED', ?)
                ON CONFLICT (transaction_id) DO NOTHING
                """;

        String auditSql = """
                INSERT INTO transaction_audit
                (transaction_id, thread_name, operation, result, duration_ms, details)
                VALUES (?, ?, 'FRAUD_ALERT', 'FLAGGED', ?, ?)
                """;

        String txnRef = (transactionId == null || transactionId.isBlank())
                ? "FRD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase()
                : transactionId;
        String normalizedChannel = (channel == null || channel.isBlank()) ? "WEB" : channel.toUpperCase();
        String details = "Account=" + accountId + ", Channel=" + normalizedChannel
                + ", Score=" + score + ", Rules=" + String.join("; ", rules);

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement psTxn = conn.prepareStatement(insertRejectedTxnSql)) {
                    psTxn.setString(1, txnRef);
                    psTxn.setBigDecimal(2, amount);
                    psTxn.setString(3, accountId);
                    psTxn.setString(4, normalizedChannel);
                    psTxn.setString(5, "Flagged by fraud engine (score " + score + ")");
                    psTxn.executeUpdate();
                }

                try (PreparedStatement psAudit = conn.prepareStatement(auditSql)) {
                    psAudit.setString(1, txnRef);
                    psAudit.setString(2, Thread.currentThread().getName());
                    psAudit.setInt(3, durationMs);
                    psAudit.setString(4, details);
                    psAudit.executeUpdate();
                }

                conn.commit();
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }
}