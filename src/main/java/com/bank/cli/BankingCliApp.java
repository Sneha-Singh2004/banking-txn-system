package com.bank.cli;

import com.bank.config.DataSourceConfig;
import com.bank.dto.AccountSummary;
import com.bank.dto.AuditLogEntry;
import com.bank.dto.InterestBatchReport;
import com.bank.dto.OrchestratedTxnResponse;
import com.bank.dto.ReconciliationReport;
import com.bank.dto.ReversalResult;
import com.bank.dto.StatementItem;
import com.bank.dto.TransactionRequest;
import com.bank.model.AccountStatus;
import com.bank.model.TransactionType;
import com.bank.service.BankingOrchestrator;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.List;
import java.util.Scanner;
import java.util.UUID;

public class BankingCliApp {
    private final BankingOrchestrator orchestrator;

    public BankingCliApp() {
        this.orchestrator = new BankingOrchestrator();
    }

    public void start() {
        try (Scanner scanner = new Scanner(System.in)) {
            boolean running = true;
            while (running) {
                printMenu();
                String choice = scanner.nextLine().trim();
                try {
                    switch (choice) {
                        case "1" -> handleOpenAccount(scanner);
                        case "2" -> handleAccountSummary(scanner);
                        case "3" -> handleTransaction(scanner, TransactionType.DEPOSIT);
                        case "4" -> handleTransaction(scanner, TransactionType.WITHDRAWAL);
                        case "5" -> handleTransaction(scanner, TransactionType.TRANSFER);
                        case "6" -> handleReversal(scanner);
                        case "7" -> handleMiniStatement(scanner);
                        case "8" -> handleCsvExport(scanner);
                        case "9" -> handleStatusUpdate(scanner);
                        case "10" -> handleEodAudit();
                        case "11" -> handleMonthlyInterest(scanner);
                        case "12" -> handleFraudAlerts(scanner);
                        case "0" -> running = false;
                        default -> System.out.println("Invalid option. Please try again.");
                    }
                } catch (Exception ex) {
                    System.out.println("Operation error: " + ex.getMessage());
                }
            }
        } finally {
            DataSourceConfig.close();
        }
        System.out.println("Banking Portal closed safely.");
    }

    private void printMenu() {
        System.out.println("\n\n=== CORE BANKING OPERATIONS PORTAL ===");
        System.out.println("1.  Open New Customer Account");
        System.out.println("2.  View Account Summary");
        System.out.println("3.  Deposit Funds");
        System.out.println("4.  Withdraw Funds");
        System.out.println("5.  Transfer Funds");
        System.out.println("6.  Reverse a Transaction");
        System.out.println("7.  View Mini Statement");
        System.out.println("8.  Export Statement to CSV");
        System.out.println("9.  Update Account Status");
        System.out.println("10. Run End-of-Day (EOD) Audit");
        System.out.println("11. Run Monthly Interest Accrual Batch");
        System.out.println("12. View Recent Fraud Alerts");
        System.out.println("0.  Exit");
        System.out.print("Select option: ");
    }

    private void handleOpenAccount(Scanner sc) throws SQLException {
        System.out.print("Account ID: ");
        String accId = sc.nextLine().trim();
        System.out.print("Full Name: ");
        String name = sc.nextLine().trim();
        System.out.print("Email: ");
        String email = sc.nextLine().trim();
        System.out.print("Phone: ");
        String phone = sc.nextLine().trim();
        System.out.print("Initial Deposit: ");
        BigDecimal deposit = new BigDecimal(sc.nextLine().trim());

        AccountSummary summary = orchestrator.openCustomerAccount(accId, name, email, phone, deposit);
        System.out.println("Account Created -> " + summary);
    }

    private void handleAccountSummary(Scanner sc) throws SQLException {
        System.out.print("Account ID: ");
        String accId = sc.nextLine().trim();
        System.out.println(orchestrator.getAccountDetails(accId));
    }

    private void handleTransaction(Scanner sc, TransactionType type) throws SQLException {
        String txnId = "TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String src = null;
        String dst = null;

        if (type == TransactionType.WITHDRAWAL || type == TransactionType.TRANSFER) {
            System.out.print("Source Account ID: ");
            src = sc.nextLine().trim();
        }
        if (type == TransactionType.DEPOSIT || type == TransactionType.TRANSFER) {
            System.out.print("Destination Account ID: ");
            dst = sc.nextLine().trim();
        }
        System.out.print("Amount: ");
        BigDecimal amount = new BigDecimal(sc.nextLine().trim());
        System.out.print("Channel (UPI/ATM/WEB): ");
        String channel = sc.nextLine().trim().toUpperCase();

        OrchestratedTxnResponse res = orchestrator.executeTransaction(
                new TransactionRequest(txnId, type, amount, src, dst, channel)
        );
        System.out.println("Result -> " + res);
    }

    private void handleReversal(Scanner sc) throws SQLException {
        System.out.print("Original Transaction ID: ");
        String origId = sc.nextLine().trim();
        System.out.print("Reversal Reason: ");
        String reason = sc.nextLine().trim();

        ReversalResult res = orchestrator.reverseTransaction(origId, reason);
        System.out.println("Reversal Result -> " + res);
    }

    private void handleMiniStatement(Scanner sc) throws SQLException {
        System.out.print("Account ID: ");
        String accId = sc.nextLine().trim();
        System.out.print("Number of recent transactions: ");
        int limit = Integer.parseInt(sc.nextLine().trim());

        List<StatementItem> items = orchestrator.getMiniStatement(accId, limit);
        items.forEach(System.out::println);
    }

    private void handleCsvExport(Scanner sc) throws SQLException, IOException {
        System.out.print("Account ID: ");
        String accId = sc.nextLine().trim();
        System.out.print("Output CSV file path (e.g. statement.csv): ");
        Path path = Path.of(sc.nextLine().trim());

        Path exported = orchestrator.exportStatementCsv(accId, 50, path);
        System.out.println("Statement exported to: " + exported.toAbsolutePath());
    }

    private void handleStatusUpdate(Scanner sc) throws SQLException {
        System.out.print("Account ID: ");
        String accId = sc.nextLine().trim();
        System.out.print("New Status (ACTIVE/INACTIVE/BLOCKED/CLOSED): ");
        AccountStatus status = AccountStatus.valueOf(sc.nextLine().trim().toUpperCase());

        orchestrator.changeAccountStatus(accId, status);
        System.out.println("Account status updated to " + status);
    }

    private void handleEodAudit() throws SQLException {
        ReconciliationReport report = orchestrator.runEndOfDayAudit();
        System.out.println("EOD Reconciliation Audit -> " + report);
    }

    private void handleMonthlyInterest(Scanner sc) throws SQLException {
        System.out.print("Billing Month (YYYY-MM, e.g. 2026-12): ");
        YearMonth cycle = YearMonth.parse(sc.nextLine().trim());
        System.out.print("Annual Interest Rate % (e.g. 4.00): ");
        BigDecimal rate = new BigDecimal(sc.nextLine().trim());

        InterestBatchReport report = orchestrator.runMonthlyInterestBatch(cycle, rate);
        System.out.println("Interest Batch Report -> " + report);
    }

    private void handleFraudAlerts(Scanner sc) throws SQLException {
        System.out.print("Number of recent alerts to view: ");
        int limit = Integer.parseInt(sc.nextLine().trim());

        List<AuditLogEntry> alerts = orchestrator.getRecentFraudAlerts(limit);
        if (alerts.isEmpty()) {
            System.out.println("No fraud alerts recorded.");
        } else {
            alerts.forEach(System.out::println);
        }
    }

    public static void main(String[] args) {
        new BankingCliApp().start();
    }
}
