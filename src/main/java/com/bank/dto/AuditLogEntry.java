package com.bank.dto;

import java.time.LocalDateTime;

public record AuditLogEntry(
        long auditId,
        String transactionId,
        LocalDateTime createdAt,
        String operation,
        String result,
        int durationMs,
        String details
) {
}