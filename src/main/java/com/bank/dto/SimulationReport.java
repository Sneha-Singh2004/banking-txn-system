package com.bank.dto;

public record SimulationReport(
        int totalTransactions,
        int threadCount,
        int successCount,
        int rejectedCount,
        int errorCount,
        long elapsedMillis,
        double transactionsPerSecond,
        double avgLatencyMillis,
        long p95LatencyMillis
) {
}