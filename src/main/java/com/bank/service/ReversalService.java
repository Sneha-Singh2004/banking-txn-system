package com.bank.service;

import com.bank.config.DataSourceConfig;
import com.bank.dto.ReversalResult;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class ReversalService {

    public ReversalResult reverseTransfer(String originalTransactionId, String reason) throws SQLException {
        if (originalTransactionId == null || originalTransactionId.isBlank()) {
            throw new IllegalArgumentException("Original transaction ID is required");
        }

        String reversalTxnId = "REV-" + originalTransactionId;
        if (reversalTxnId.length() > 40) {
            throw new IllegalArgumentException("Reversal transaction ID exceeds 40 characters");
        }

        long startNs = System.nanoTime();

        String checkReversalSql = "SELECT 1 FROM \"transaction\" WHERE transaction_id = ?";
        String fetchOriginalSql = """
                SELECT type, amount, source_account, dest_account, status
                FROM "transaction"
                WHERE transaction_id = ?
                """;
        String lockAccountSql = "SELECT balance, status FROM account WHERE account_id = ? FOR UPDATE";
        String debitAccountSql = "UPDATE account SET balance = balance - ?, version = version + 1 WHERE account_id = ?";
        String creditAccountSql = "UPDATE account SET balance = balance + ?, version = version + 1 WHERE account_id = ?";
        String insertReversalTxnSql = """
                INSERT INTO "transaction"
                (transaction_id, type, amount, source_account, dest_account, channel, status, reason)
                VALUES (?, 'TRANSFER', ?, ?, ?, 'REVERSAL', 'SUCCESS', ?)
                """;
        String insertAuditSql = """
                INSERT INTO transaction_audit
                (transaction_id, thread_name, operation, result, duration_ms, details)
                VALUES (?, ?, 'REVERSAL', 'SUCCESS', ?, ?)
                """;

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement psCheck = conn.prepareStatement(checkReversalSql)) {
                    psCheck.setString(1, reversalTxnId);
                    try (ResultSet rs = psCheck.executeQuery()) {
                        if (rs.next()) {
                            conn.rollback();
                            return new ReversalResult(false, originalTransactionId, reversalTxnId,
                                    BigDecimal.ZERO, "Transaction already reversed");
                        }
                    }
                }

                String type;
                BigDecimal amount;
                String originalSender;
                String originalReceiver;
                String status;

                try (PreparedStatement psOrig = conn.prepareStatement(fetchOriginalSql)) {
                    psOrig.setString(1, originalTransactionId);
                    try (ResultSet rs = psOrig.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return new ReversalResult(false, originalTransactionId, reversalTxnId,
                                    BigDecimal.ZERO, "Original transaction not found");
                        }
                        type = rs.getString("type");
                        amount = rs.getBigDecimal("amount");
                        originalSender = rs.getString("source_account");
                        originalReceiver = rs.getString("dest_account");
                        status = rs.getString("status");
                    }
                }

                if (!"TRANSFER".equals(type)) {
                    conn.rollback();
                    return new ReversalResult(false, originalTransactionId, reversalTxnId,
                            BigDecimal.ZERO, "Only TRANSFER transactions can be reversed");
                }

                if (!"SUCCESS".equals(status)) {
                    conn.rollback();
                    return new ReversalResult(false, originalTransactionId, reversalTxnId,
                            BigDecimal.ZERO, "Only SUCCESS transactions can be reversed");
                }

                String firstLock = originalReceiver.compareTo(originalSender) < 0 ? originalReceiver : originalSender;
                String secondLock = originalReceiver.compareTo(originalSender) < 0 ? originalSender : originalReceiver;

                BigDecimal receiverBalance = BigDecimal.ZERO;
                String receiverStatus = "";
                String senderStatus = "";

                for (String accId : new String[]{firstLock, secondLock}) {
                    try (PreparedStatement psLock = conn.prepareStatement(lockAccountSql)) {
                        psLock.setString(1, accId);
                        try (ResultSet rs = psLock.executeQuery()) {
                            if (!rs.next()) {
                                conn.rollback();
                                return new ReversalResult(false, originalTransactionId, reversalTxnId,
                                        BigDecimal.ZERO, "Account missing during reversal: " + accId);
                            }
                            if (accId.equals(originalReceiver)) {
                                receiverBalance = rs.getBigDecimal("balance");
                                receiverStatus = rs.getString("status");
                            } else {
                                senderStatus = rs.getString("status");
                            }
                        }
                    }
                }

                if (!"ACTIVE".equals(receiverStatus) || !"ACTIVE".equals(senderStatus)) {
                    conn.rollback();
                    return new ReversalResult(false, originalTransactionId, reversalTxnId,
                            BigDecimal.ZERO, "Both accounts must be ACTIVE for reversal");
                }

                if (receiverBalance.compareTo(amount) < 0) {
                    conn.rollback();
                    return new ReversalResult(false, originalTransactionId, reversalTxnId,
                            BigDecimal.ZERO, "Insufficient balance in receiver account for reversal");
                }

                try (PreparedStatement psDebit = conn.prepareStatement(debitAccountSql)) {
                    psDebit.setBigDecimal(1, amount);
                    psDebit.setString(2, originalReceiver);
                    psDebit.executeUpdate();
                }

                try (PreparedStatement psCredit = conn.prepareStatement(creditAccountSql)) {
                    psCredit.setBigDecimal(1, amount);
                    psCredit.setString(2, originalSender);
                    psCredit.executeUpdate();
                }

                String reversalReason = (reason == null || reason.isBlank())
                        ? "Reversal for " + originalTransactionId
                        : reason;

                try (PreparedStatement psInsertTxn = conn.prepareStatement(insertReversalTxnSql)) {
                    psInsertTxn.setString(1, reversalTxnId);
                    psInsertTxn.setBigDecimal(2, amount);
                    psInsertTxn.setString(3, originalReceiver);
                    psInsertTxn.setString(4, originalSender);
                    psInsertTxn.setString(5, reversalReason);
                    psInsertTxn.executeUpdate();
                }

                int durationMs = (int) ((System.nanoTime() - startNs) / 1_000_000L);
                try (PreparedStatement psAudit = conn.prepareStatement(insertAuditSql)) {
                    psAudit.setString(1, reversalTxnId);
                    psAudit.setString(2, Thread.currentThread().getName());
                    psAudit.setInt(3, durationMs);
                    psAudit.setString(4, "Reversed " + originalTransactionId + ": " + reversalReason);
                    psAudit.executeUpdate();
                }

                conn.commit();
                return new ReversalResult(true, originalTransactionId, reversalTxnId,
                        amount, "Reversal completed successfully");
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }
}