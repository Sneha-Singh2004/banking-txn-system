package com.bank.dto;

import java.math.BigDecimal;

public record ReconciliationReport(
        long totalAccounts,
        long negativeBalanceAccounts,
        BigDecimal totalSystemLiquidity,
        long totalSuccessTransactions,
        BigDecimal totalDepositVolume,
        BigDecimal totalWithdrawalVolume,
        BigDecimal totalTransferVolume,
        boolean healthy
) {
}