package com.bank.service;

import com.bank.config.DataSourceConfig;
import com.bank.dto.AuditLogEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class SecurityAuditService {

    public List<AuditLogEntry> getRecentFraudAlerts(int limit) throws SQLException {
        if (limit <= 0) {
            throw new IllegalArgumentException("Limit must be positive");
        }

        String sql = """
                SELECT *
                FROM transaction_audit
                WHERE operation = 'FRAUD_ALERT'
                ORDER BY audit_id DESC
                LIMIT ?
                """;

        List<AuditLogEntry> alerts = new ArrayList<>();
        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setReadOnly(true);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    ResultSetMetaData meta = rs.getMetaData();
                    int colCount = meta.getColumnCount();

                    while (rs.next()) {
                        LocalDateTime eventTime = null;
                        for (int i = 1; i <= colCount; i++) {
                            Object val = rs.getObject(i);
                            if (val instanceof Timestamp ts) {
                                eventTime = ts.toLocalDateTime();
                                break;
                            }
                        }

                        alerts.add(new AuditLogEntry(
                                rs.getLong("audit_id"),
                                rs.getString("transaction_id"),
                                eventTime,
                                rs.getString("operation"),
                                rs.getString("result"),
                                rs.getInt("duration_ms"),
                                rs.getString("details")
                        ));
                    }
                }
            }
        }
        return alerts;
    }

    public long countTotalFraudAlerts() throws SQLException {
        String sql = "SELECT COUNT(*) FROM transaction_audit WHERE operation = 'FRAUD_ALERT'";
        try (Connection conn = DataSourceConfig.getDataSource().getConnection()) {
            conn.setReadOnly(true);
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }
}