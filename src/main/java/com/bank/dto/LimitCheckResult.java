package com.bank.dto;

import java.math.BigDecimal;

public record LimitCheckResult(
        boolean allowed,
        BigDecimal dailyUsed,
        BigDecimal dailyRemaining,
        String reason
) {
}