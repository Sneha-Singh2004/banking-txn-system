package com.bank.benchmark;

import com.bank.config.DataSourceConfig;
import com.bank.dto.ReconciliationReport;
import com.bank.dto.SimulationReport;
import com.bank.dto.TransactionRequest;
import com.bank.dto.TransactionResult;
import com.bank.model.TransactionStatus;
import com.bank.model.TransactionType;
import com.bank.service.AccountService;
import com.bank.service.BankingService;
import com.bank.service.ReconciliationService;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

public class TransactionSimulator {

    private final AccountService accountService;
    private final BankingService bankingService;

    public TransactionSimulator() {
        this.accountService = new AccountService();
        this.bankingService = new BankingService();
    }

    public SimulationReport runLoadSimulation(int accountCount, int totalTransactions, int threadCount)
            throws SQLException, InterruptedException {

        String batchTag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        List<String> accountIds = new ArrayList<>(accountCount);

        for (int i = 1; i <= accountCount; i++) {
            String accId = String.format("SIM-%s-%02d", batchTag, i);
            accountService.openAccount(
                    accId,
                    "Load User " + i,
                    "sim." + batchTag.toLowerCase() + "." + i + "@bank.in",
                    String.format("98000%05d", i),
                    new BigDecimal("100000.00")
            );
            accountIds.add(accId);
        }

        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(totalTransactions);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);
        ConcurrentLinkedQueue<Long> latenciesMs = new ConcurrentLinkedQueue<>();

        String[] channels = {"UPI", "ATM", "WEB"};
        long startWallNs = System.nanoTime();

        try {
            for (int i = 1; i <= totalTransactions; i++) {
                final int seq = i;
                pool.submit(() -> {
                    long txnStartNs = System.nanoTime();
                    try {
                        ThreadLocalRandom rnd = ThreadLocalRandom.current();
                        int roll = rnd.nextInt(100);
                        String txnId = String.format("TXN-%s-%06d", batchTag, seq);
                        BigDecimal amount = BigDecimal.valueOf(rnd.nextInt(10, 500))
                                .setScale(2);
                        String channel = channels[rnd.nextInt(channels.length)];

                        TransactionRequest req;
                        if (roll < 70) {
                            int srcIdx = rnd.nextInt(accountCount);
                            int dstIdx = (srcIdx + 1 + rnd.nextInt(accountCount - 1)) % accountCount;
                            req = new TransactionRequest(
                                    txnId, TransactionType.TRANSFER, amount,
                                    accountIds.get(srcIdx), accountIds.get(dstIdx), channel
                            );
                        } else if (roll < 85) {
                            String dst = accountIds.get(rnd.nextInt(accountCount));
                            req = new TransactionRequest(
                                    txnId, TransactionType.DEPOSIT, amount, null, dst, "WEB"
                            );
                        } else {
                            String src = accountIds.get(rnd.nextInt(accountCount));
                            req = new TransactionRequest(
                                    txnId, TransactionType.WITHDRAWAL, amount, src, null, channel
                            );
                        }

                        TransactionResult res = bankingService.processTransaction(req);
                        if (res.getStatus() == TransactionStatus.SUCCESS) {
                            successCount.incrementAndGet();
                        } else {
                            rejectedCount.incrementAndGet();
                        }
                    } catch (Exception ex) {
                        errorCount.incrementAndGet();
                    } finally {
                        long durationMs = (System.nanoTime() - txnStartNs) / 1_000_000L;
                        latenciesMs.add(durationMs);
                        latch.countDown();
                    }
                });
            }

            latch.await();
        } finally {
            pool.shutdown();
        }

        long elapsedMs = Math.max(1L, (System.nanoTime() - startWallNs) / 1_000_000L);
        double tps = (totalTransactions * 1000.0) / elapsedMs;

        List<Long> sorted = new ArrayList<>(latenciesMs);
        Collections.sort(sorted);

        double avgLatency = sorted.stream().mapToLong(Long::longValue).average().orElse(0.0);
        long p95Latency = sorted.isEmpty() ? 0L : sorted.get((int) Math.floor(0.95 * (sorted.size() - 1)));

        return new SimulationReport(
                totalTransactions,
                threadCount,
                successCount.get(),
                rejectedCount.get(),
                errorCount.get(),
                elapsedMs,
                Math.round(tps * 100.0) / 100.0,
                Math.round(avgLatency * 100.0) / 100.0,
                p95Latency
        );
    }

    public static void main(String[] args) throws Exception {
        int accounts = (args.length > 0) ? Integer.parseInt(args[0]) : 10;
        int txns = (args.length > 1) ? Integer.parseInt(args[1]) : 2000;
        int threads = (args.length > 2) ? Integer.parseInt(args[2]) : 16;

        try {
            TransactionSimulator simulator = new TransactionSimulator();
            SimulationReport report = simulator.runLoadSimulation(accounts, txns, threads);
            System.out.println("=== HIGH-THROUGHPUT SIMULATION REPORT ===");
            System.out.println(report);

            ReconciliationReport audit = new ReconciliationService().runEndOfDayAudit();
            System.out.println("=== POST-SIMULATION EOD AUDIT ===");
            System.out.println(audit);
        } finally {
            DataSourceConfig.close();
        }
    }
}