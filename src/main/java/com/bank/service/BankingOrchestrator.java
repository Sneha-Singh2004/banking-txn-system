package com.bank.service;

import com.bank.dto.AccountSummary;
import com.bank.dto.AuditLogEntry;
import com.bank.dto.FraudAssessment;
import com.bank.dto.InterestBatchReport;
import com.bank.dto.LimitCheckResult;
import com.bank.dto.OrchestratedTxnResponse;
import com.bank.dto.ReconciliationReport;
import com.bank.dto.ReversalResult;
import com.bank.dto.StatementItem;
import com.bank.dto.TransactionRequest;
import com.bank.dto.TransactionResult;
import com.bank.model.AccountStatus;
import com.bank.model.TransactionStatus;
import com.bank.model.TransactionType;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.List;

public class BankingOrchestrator {

    private final AccountService accountService;
    private final TransactionLimitService limitService;
    private final FraudDetectionService fraudService;
    private final BankingService bankingService;
    private final ReversalService reversalService;
    private final ReportingService reportingService;
    private final ExportService exportService;
    private final ReconciliationService reconciliationService;
    private final InterestAccrualService interestService;
    private final SecurityAuditService securityAuditService;

    public BankingOrchestrator() {
        this.accountService = new AccountService();
        this.limitService = new TransactionLimitService();
        this.fraudService = new FraudDetectionService();
        this.bankingService = new BankingService();
        this.reversalService = new ReversalService();
        this.reportingService = new ReportingService();
        this.exportService = new ExportService(this.reportingService);
        this.reconciliationService = new ReconciliationService();
        this.interestService = new InterestAccrualService();
        this.securityAuditService = new SecurityAuditService();
    }

    public BankingOrchestrator(AccountService accountService,
                               TransactionLimitService limitService,
                               BankingService bankingService,
                               ReversalService reversalService,
                               ReportingService reportingService,
                               ExportService exportService,
                               ReconciliationService reconciliationService) {
        this.accountService = accountService;
        this.limitService = limitService;
        this.fraudService = new FraudDetectionService();
        this.bankingService = bankingService;
        this.reversalService = reversalService;
        this.reportingService = reportingService;
        this.exportService = exportService;
        this.reconciliationService = reconciliationService;
        this.interestService = new InterestAccrualService();
        this.securityAuditService = new SecurityAuditService();
    }

    public AccountSummary openCustomerAccount(String accountId, String fullName, String email,
                                              String phone, BigDecimal initialDeposit) throws SQLException {
        return accountService.openAccount(accountId, fullName, email, phone, initialDeposit);
    }

    public AccountSummary getAccountDetails(String accountId) throws SQLException {
        return accountService.getAccountSummary(accountId);
    }

    public void changeAccountStatus(String accountId, AccountStatus status) throws SQLException {
        accountService.updateAccountStatus(accountId, status);
    }

    public OrchestratedTxnResponse executeTransaction(TransactionRequest request) throws SQLException {
        BigDecimal remainingAfter = null;

        if (request.getType() == TransactionType.WITHDRAWAL || request.getType() == TransactionType.TRANSFER) {
            LimitCheckResult limitCheck = limitService.evaluateDebitLimit(
                    request.getSourceAccount(),
                    request.getChannel(),
                    request.getAmount()
            );

            if (!limitCheck.allowed()) {
                return new OrchestratedTxnResponse(
                        request.getTransactionId(),
                        TransactionStatus.REJECTED,
                        true,
                        limitCheck.dailyRemaining(),
                        limitCheck.reason()
                );
            }
            remainingAfter = limitCheck.dailyRemaining();

            FraudAssessment fraudCheck = fraudService.evaluateTransactionRisk(
                    request.getTransactionId(),
                    request.getSourceAccount(),
                    request.getAmount(),
                    request.getChannel()
            );

            if (fraudCheck.flagged()) {
                return new OrchestratedTxnResponse(
                        request.getTransactionId(),
                        TransactionStatus.REJECTED,
                        false,
                        remainingAfter,
                        "Blocked by fraud guardrail (" + fraudCheck.riskLevel() + ", score="
                                + fraudCheck.riskScore() + "): " + String.join("; ", fraudCheck.triggeredRules())
                );
            }
        }

        TransactionResult result = bankingService.processTransaction(request);
        String msg = (result.getStatus() == TransactionStatus.SUCCESS)
                ? "Transaction processed successfully"
                : "Transaction rejected or failed by core engine";

        return new OrchestratedTxnResponse(
                request.getTransactionId(),
                result.getStatus(),
                false,
                remainingAfter,
                msg
        );
    }

    public ReversalResult reverseTransaction(String originalTransactionId, String reason) throws SQLException {
        return reversalService.reverseTransfer(originalTransactionId, reason);
    }

    public List<StatementItem> getMiniStatement(String accountId, int limit) throws SQLException {
        return reportingService.getMiniStatement(accountId, limit);
    }

    public Path exportStatementCsv(String accountId, int limit, Path outputPath) throws SQLException, IOException {
        return exportService.exportMiniStatementCsv(accountId, limit, outputPath);
    }

    public ReconciliationReport runEndOfDayAudit() throws SQLException {
        return reconciliationService.runEndOfDayAudit();
    }

    public InterestBatchReport runMonthlyInterestBatch(YearMonth cycle, BigDecimal annualRate) throws SQLException {
        return interestService.applyMonthlyInterest(cycle, annualRate);
    }

    public List<AuditLogEntry> getRecentFraudAlerts(int limit) throws SQLException {
        return securityAuditService.getRecentFraudAlerts(limit);
    }
}