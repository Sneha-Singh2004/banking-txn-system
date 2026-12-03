package com.bank.benchmark;

import com.bank.dto.ReconciliationReport;
import com.bank.dto.SimulationReport;
import com.bank.service.ReconciliationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransactionSimulatorTest {

    @Test
    @DisplayName("1. Concurrent 500-transaction stress simulation must complete with zero errors and healthy EOD audit")
    void testConcurrentLoadSimulationIntegrity() throws Exception {
        TransactionSimulator simulator = new TransactionSimulator();
        SimulationReport report = simulator.runLoadSimulation(8, 500, 12);

        System.out.println("Benchmark Output -> " + report);

        assertEquals(500, report.totalTransactions());
        assertEquals(0, report.errorCount());
        assertEquals(500, report.successCount() + report.rejectedCount());
        assertTrue(report.transactionsPerSecond() > 0);

        ReconciliationReport audit = new ReconciliationService().runEndOfDayAudit();
        assertTrue(audit.healthy());
        assertEquals(0, audit.negativeBalanceAccounts());
    }
}