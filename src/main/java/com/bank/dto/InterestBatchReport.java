package com.bank.dto;

import java.math.BigDecimal;
import java.time.YearMonth;

public record InterestBatchReport(
        YearMonth billingCycle,
        BigDecimal annualRatePercent,
        int creditedAccounts,
        int skippedAccounts,
        BigDecimal totalInterestCredited
) {
}