package com.bank.dto;

import com.bank.model.TransactionStatus;

import java.math.BigDecimal;

public record OrchestratedTxnResponse(
        String transactionId,
        TransactionStatus status,
        boolean blockedByLimit,
        BigDecimal dailyLimitRemaining,
        String message
) {
}