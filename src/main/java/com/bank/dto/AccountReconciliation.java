package com.bank.dto;

import java.math.BigDecimal;

public record AccountReconciliation(
        String accountId,
        BigDecimal openingBalance,
        BigDecimal totalCredits,
        BigDecimal totalDebits,
        BigDecimal expectedBalance,
        BigDecimal actualBalance,
        BigDecimal discrepancy,
        boolean matched
) {
}