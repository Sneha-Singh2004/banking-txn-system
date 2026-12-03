package com.bank.cli;

import com.bank.config.DataSourceConfig;
import com.bank.dto.AccountSummary;
import com.bank.dto.OrchestratedTxnResponse;
import com.bank.dto.ReconciliationReport;
import com.bank.dto.ReversalResult;
import com.bank.dto.StatementItem;
import com.bank.dto.TransactionRequest;
import com.bank.model.TransactionType;
import com.bank.service.BankingOrchestrator;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;
import java.util.UUID;

public class BankingCliApp {

    public static void main(String[] args) {
        BankingOrchestrator orchestrator = new BankingOrchestrator();

        try (Scanner scanner = new Scanner(System.in)) {
            boolean running = true;
            System.out.println("=== CORE BANKING SYSTEM PORTAL ===");

            while (running) {
                System.out.println("\n1. Open New Account");
                System.out.println("2. Check Account Summary");
                System.out.println("3. Deposit Funds");
                System.out.println("4. Withdraw Funds");
                System.out.println("5. Transfer Funds");
                System.out.println("6. Reverse Transfer");
                System.out.println("7. View Mini-Statement");
                System.out.println("8. Export Mini-Statement CSV");
                System.out.println("9. Run End-of-Day Audit");
                System.out.println("0. Exit");
                System.out.print("Select option: ");

                String choice = scanner.nextLine().trim();
                try {
                    switch (choice) {
                        case "1" -> {
                            System.out.print("Account ID: ");
                            String accId = scanner.nextLine().trim();
                            System.out.print("Customer Name: ");
                            String name = scanner.nextLine().trim();
                            System.out.print("Email: ");
                            String email = scanner.nextLine().trim();
                            System.out.print("Phone: ");
                            String phone = scanner.nextLine().trim();
                            System.out.print("Initial Deposit: ");
                            BigDecimal deposit = new BigDecimal(scanner.nextLine().trim());

                            AccountSummary summary = orchestrator.openCustomerAccount(accId, name, email, phone, deposit);
                            System.out.println("Account opened: " + summary);
                        }
                        case "2" -> {
                            System.out.print("Account ID: ");
                            String accId = scanner.nextLine().trim();
                            System.out.println(orchestrator.getAccountDetails(accId));
                        }
                        case "3" -> {
                            System.out.print("Destination Account ID: ");
                            String dst = scanner.nextLine().trim();
                            System.out.print("Amount: ");
                            BigDecimal amt = new BigDecimal(scanner.nextLine().trim());
                            String txnId = "TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

                            OrchestratedTxnResponse res = orchestrator.executeTransaction(
                                    new TransactionRequest(txnId, TransactionType.DEPOSIT, amt, null, dst, "WEB")
                            );
                            System.out.println(res);
                        }
                        case "4" -> {
                            System.out.print("Source Account ID: ");
                            String src = scanner.nextLine().trim();
                            System.out.print("Amount: ");
                            BigDecimal amt = new BigDecimal(scanner.nextLine().trim());
                            System.out.print("Channel (ATM/UPI/WEB): ");
                            String ch = scanner.nextLine().trim().toUpperCase();
                            String txnId = "TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

                            OrchestratedTxnResponse res = orchestrator.executeTransaction(
                                    new TransactionRequest(txnId, TransactionType.WITHDRAWAL, amt, src, null, ch)
                            );
                            System.out.println(res);
                        }
                        case "5" -> {
                            System.out.print("Source Account ID: ");
                            String src = scanner.nextLine().trim();
                            System.out.print("Destination Account ID: ");
                            String dst = scanner.nextLine().trim();
                            System.out.print("Amount: ");
                            BigDecimal amt = new BigDecimal(scanner.nextLine().trim());
                            System.out.print("Channel (UPI/WEB): ");
                            String ch = scanner.nextLine().trim().toUpperCase();
                            String txnId = "TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

                            OrchestratedTxnResponse res = orchestrator.executeTransaction(
                                    new TransactionRequest(txnId, TransactionType.TRANSFER, amt, src, dst, ch)
                            );
                            System.out.println(res);
                        }
                        case "6" -> {
                            System.out.print("Original Transaction ID: ");
                            String origId = scanner.nextLine().trim();
                            System.out.print("Reversal Reason: ");
                            String reason = scanner.nextLine().trim();

                            ReversalResult rev = orchestrator.reverseTransaction(origId, reason);
                            System.out.println(rev);
                        }
                        case "7" -> {
                            System.out.print("Account ID: ");
                            String accId = scanner.nextLine().trim();
                            List<StatementItem> items = orchestrator.getMiniStatement(accId, 10);
                            items.forEach(System.out::println);
                        }
                        case "8" -> {
                            System.out.print("Account ID: ");
                            String accId = scanner.nextLine().trim();
                            Path file = Path.of("reports", accId + "_statement.csv");
                            Path saved = orchestrator.exportStatementCsv(accId, 20, file);
                            System.out.println("CSV saved to: " + saved.toAbsolutePath());
                        }
                        case "9" -> {
                            ReconciliationReport report = orchestrator.runEndOfDayAudit();
                            System.out.println(report);
                        }
                        case "0" -> running = false;
                        default -> System.out.println("Invalid option.");
                    }
                } catch (Exception ex) {
                    System.out.println("Operation error: " + ex.getMessage());
                }
            }
        } finally {
            DataSourceConfig.close();
        }
    }
}