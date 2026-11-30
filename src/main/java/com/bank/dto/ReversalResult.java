package com.bank.dto;

import java.math.BigDecimal;

public record ReversalResult(
        boolean reversed,
        String originalTransactionId,
        String reversalTransactionId,
        BigDecimal refundedAmount,
        String message
) {
}