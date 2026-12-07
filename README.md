# Core Banking Transaction Processing System (banking-txn-system)

A modular, ACID-compliant Core Banking Backend built in **Java 17+** and **PostgreSQL 16** using **JDBC**, **HikariCP connection pooling**, and **JUnit 5** integration tests.

## Key Architectural Highlights
- **ACID Transaction Engine (BankingService)**: Deposits, withdrawals, and bidirectional transfers with BigDecimal precision.
- **Deadlock Prevention**: Pessimistic row locks (SELECT ... FOR UPDATE) in deterministic alphabetical account order.
- **Multi-Gate Security Pipeline (BankingOrchestrator)**: Channel/daily debit limits (TransactionLimitService) + 10-minute sliding-window velocity & high-value fraud guardrails (FraudDetectionService).
- **Idempotent Reversals & Batch Operations**: Safe transfer reversals (ReversalService), monthly pro-rata savings interest (InterestAccrualService), and End-of-Day reconciliation (ReconciliationService).
- **Concurrency Benchmarking (TransactionSimulator)**: Multi-threaded TPS, average latency, and P95 latency benchmarking.

## Tech Stack
- Java 17+, PostgreSQL 16, JDBC, HikariCP, Apache Maven, JUnit 5 (33 integration tests)

## Run Commands
- Run tests: mvn test
- Run CLI portal: mvn compile exec:java -Dexec.mainClass=com.bank.cli.BankingCliApp
- Run load benchmark: mvn compile exec:java -Dexec.mainClass=com.bank.benchmark.TransactionSimulator -Dexec.args='10 2000 16'
