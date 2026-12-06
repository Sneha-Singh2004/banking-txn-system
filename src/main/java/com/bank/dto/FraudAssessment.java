package com.bank.dto;

import java.util.List;

public record FraudAssessment(
        String accountId,
        int riskScore,
        String riskLevel,
        boolean flagged,
        List<String> triggeredRules
) {
}