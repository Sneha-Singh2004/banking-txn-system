package com.bank.service;

import com.bank.config.DataSourceConfig;
import com.bank.dto.LimitCheckResult;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Map;

public class TransactionLimitService {

    private static final Map<String, BigDecimal> SINGLE_TXN_LIMITS = Map.of(
            "ATM", new BigDecimal("25000.00"),
            "UPI", new BigDecimal("50000.00"),
            "WEB", new BigDecimal("200000.00")
    );

    private static final Map<String, BigDecimal> DAILY_DEBIT_LIMITS = Map.of(
            "ATM", new BigDecimal("50000.00"),
            "UPI", new BigDecimal("100000.00"),
            "WEB", new BigDecimal("500000.00")
    );

    public LimitCheckResult evaluateDebitLimit(String accountId, String channel, BigDecimal requestedAmount)
            throws SQLException {
        if (requestedAmount == null || requestedAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Requested amount must be positive");
        }

        String normalizedChannel = (channel == null) ? "WEB" : channel.toUpperCase();
        BigDecimal singleLimit = SINGLE_TXN_LIMITS.getOrDefault(normalizedChannel, new BigDecimal("50000.00"));
        BigDecimal dailyLimit = DAILY_DEBIT_LIMITS.getOrDefault(normalizedChannel, new BigDecimal("100000.00"));

        BigDecimal usedToday = fetchTodayChannelDebit(accountId, normalizedChannel);
        BigDecimal remaining = dailyLimit.subtract(usedToday).max(BigDecimal.ZERO);

        if (requestedAmount.compareTo(singleLimit) > 0) {
            return new LimitCheckResult(
                    false,
                    usedToday,
                    remaining,
                    "Amount exceeds single-transaction limit of " + singleLimit + " for channel " + normalizedChannel
            );
        }

        if (usedToday.add(requestedAmount).compareTo(dailyLimit) > 0) {
            return new LimitCheckResult(
                    false,
                    usedToday,
                    remaining,
                    "Amount exceeds daily debit limit of " + dailyLimit + " for channel " + normalizedChannel
            );
        }

        return new LimitCheckResult(
                true,
                usedToday,
                remaining.subtract(requestedAmount),
                "Within daily and per-transaction limits"
        );
    }

    private BigDecimal fetchTodayChannelDebit(String accountId, String channel) throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(amount), 0) AS total_debit
                FROM "transaction"
                WHERE source_account = ?
                  AND channel = ?
                  AND status = 'SUCCESS'
                  AND type IN ('WITHDRAWAL', 'TRANSFER')
                  AND created_at >= ?
                """;

        Timestamp startOfToday = Timestamp.valueOf(LocalDate.now().atStartOfDay());

        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setReadOnly(true);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, accountId);
                ps.setString(2, channel);
                ps.setTimestamp(3, startOfToday);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getBigDecimal("total_debit");
                    }
                    return BigDecimal.ZERO;
                }
            }
        }
    }
}