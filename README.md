# Financial Ledger Engine — XOF

A production-oriented financial ledger simulation built with **Java, Spring Boot, PostgreSQL, and Kafka**.

The project demonstrates core engineering principles behind wallet and payment systems: double-entry accounting, immutable ledger records, idempotent operations, concurrency control, balance projections, reversals, reconciliation, and reliable event publishing.

> **Disclaimer:** This is an educational portfolio project. It is not a certified banking system and must not be used to process real customer funds.

## Why this project?

Financial systems require more than CRUD operations. Every monetary operation must preserve accounting integrity, remain safe under retries and concurrent requests, and provide a reliable audit trail.

This project explores how to design and implement those guarantees in a clear, testable architecture.

## Key features

- **Double-entry accounting** — every posted journal is balanced: total debits equal total credits.
- **Immutable ledger** — posted entries are never updated or deleted; corrections use compensating entries.
- **Wallet operations** — credit, debit, and wallet-to-wallet transfers in XOF.
- **Idempotency** — safely handles request retries and rejects reuse of a key with a different payload.
- **Concurrency control** — protects wallet balances from race conditions and overspending.
- **Reversals and adjustments** — auditable correction flows without rewriting financial history.
- **Balance projections** — fast balance reads derived from the ledger and rebuildable when needed.
- **Transactional outbox** — publishes domain events reliably to Kafka after database commits.
- **Reconciliation** — compares ledger-derived balances with stored projections.
- **Automated tests** — validates accounting and transaction invariants, including concurrent operations.

## Architecture

The application starts as a **modular monolith** with PostgreSQL as the source of truth for financial transactions. Kafka is used for asynchronous event distribution.

```mermaid
flowchart LR
    Client[API Client] --> API[Spring Boot REST API]
    API --> App[Application Services]
    App --> DB[(PostgreSQL)]
    DB --> Ledger[Immutable Ledger]
    DB --> Balance[Balance Projections]
    DB --> Outbox[Transactional Outbox]
    Outbox --> Publisher[Outbox Publisher]
    Publisher --> Kafka[(Kafka)]
    Kafka --> Consumers[Event Consumers]
```

The ledger, balance projection, transaction record, idempotency result, and outbox event are persisted within the same database transaction.

## Technology stack

| Area          | Technology                                       |
| ------------- | ------------------------------------------------ |
| Language      | Java 21                                          |
| Backend       | Spring Boot 4.2                                  |
| Database      | PostgreSQL 16                                    |
| Migrations    | Flyway                                           |
| Messaging     | Apache Kafka                                     |
| API           | REST / JSON                                      |
| Testing       | JUnit 5, Testcontainers                          |
| Runtime       | Docker / Docker Compose                          |
| Observability | Structured logging (metrics and tracing planned) |

## Accounting principles

- Monetary amounts are represented as integer minor units using `long` / `BIGINT`; floating-point types are not used.
- Each journal must balance: `total debits = total credits`.
- Wallet accounts are liabilities (`WALLET_LIABILITY`, normal balance `CREDIT`): credits increase the amount owed to the wallet holder; debits decrease it. Signed balance = `SUM(credits) - SUM(debits)`.
- External deposits and withdrawals use one system asset account, `CLEARING_ASSET` / `SYS-CLEARING-XOF` (normal balance `DEBIT`). Signed balance = `SUM(debits) - SUM(credits)`. Suspense and fee accounts are outside the first slice.
- A wallet projection keeps `ledger_balance` and `available_balance` equal to that liability balance. Both stay non-negative. The clearing account has no projection row.
- Posted ledger entries are immutable. A reversal creates a new transaction with compensating entries.

## Example scenario

Starting balances:

| Wallet   |     Balance |
| -------- | ----------: |
| Wallet A | 100,000 XOF |
| Wallet B |  50,000 XOF |

Operations:

1. Wallet A transfers 25,000 XOF to Wallet B.
2. Wallet A transfers 10,000 XOF to Wallet B.
3. The first transfer is fully reversed.

Final balances:

| Wallet    |         Balance |
| --------- | --------------: |
| Wallet A  |      90,000 XOF |
| Wallet B  |      60,000 XOF |
| **Total** | **150,000 XOF** |

The total value is preserved throughout the scenario.

## Getting started

### Prerequisites

- Java 21 (the build enforces 21+)
- Docker, for PostgreSQL via Testcontainers and Compose
- Maven wrapper (`./mvnw`), checked in with the project

### Run locally

```bash
docker compose up -d
./mvnw test
./mvnw spring-boot:run
```

PostgreSQL listens on `localhost:5432` (`ledger` / `ledger`, database `ledger`). Kafka listens on `localhost:9092`. The API listens on port `8080`. `docker compose up -d` starts both PostgreSQL and Kafka.

A failed Kafka publish does not roll back a committed journal. The outbox row stays `PENDING` and is retried with backoff. After five failed attempts it becomes `DEAD`. The `ledger-demo` consumer deduplicates on `eventId`.

### Current slice

Implemented and covered by tests: money and balanced journals, wallets, the clearing account, idempotent credits, debits, transfers and full reversals, pessimistic wallet locks, balance projections updated in the same database transaction, and the transactional outbox. Each posted journal inserts one `ledger.transaction.posted` event in that same transaction. A separate publisher sends it to Kafka after commit. SIM-07 covers a stopped broker, recovery, and duplicate delivery.

Not implemented yet: adjustments, reconciliation and projection rebuild, authentication, and wallet suspend/close endpoints. Wallets are created `ACTIVE`.

## API overview

The REST API is versioned under `/api/v1`.

| Method | Resource                                         | Purpose                                   |
| ------ | ------------------------------------------------ | ----------------------------------------- |
| `POST` | `/api/v1/wallets`                                | Create a wallet and its liability account |
| `GET`  | `/api/v1/wallets/{walletId}`                     | Retrieve a wallet                         |
| `GET`  | `/api/v1/wallets/{walletId}/balance`             | Read the balance projection               |
| `GET`  | `/api/v1/wallets/{walletId}/entries`             | List ledger entries for the wallet        |
| `POST` | `/api/v1/transactions/credits`                   | Credit a wallet from clearing             |
| `POST` | `/api/v1/transactions/debits`                    | Debit a wallet toward clearing            |
| `POST` | `/api/v1/transactions/transfers`                 | Transfer between two wallets              |
| `GET`  | `/api/v1/transactions/{transactionId}`           | Retrieve a financial transaction          |
| `GET`  | `/api/v1/transactions/{transactionId}/entries`   | Retrieve its journal                      |
| `POST` | `/api/v1/transactions/{transactionId}/reversals` | Post a full reversal                      |

`POST /api/v1/adjustments` and `POST /api/v1/reconciliation/runs` are specified and not implemented in this slice.

Financial commands require an `Idempotency-Key` header. Optional headers: `X-Correlation-Id`, `X-Initiated-By` (default `api-client`).

### Idempotency contract

- Scope, until authentication exists, is the operation name: `credit`, `debit`, `transfer`, `reversal`.
- The first execution returns its natural status. A posted journal returns `201 Created` and the transaction body.
- An identical retry returns the stored status and the same JSON document. Property order can differ because the body is stored as JSONB. It does not post again.
- The same key with a different payload returns `409` and `IDEMPOTENCY_CONFLICT`.
- The key, the journal, the projection, the outbox event, and the stored response commit in one PostgreSQL transaction. A concurrent duplicate waits on the unique constraint, then reads the committed result. A business rejection stores no outbox event.
- A committed business rejection (for example insufficient funds) is stored and replayed. A later attempt needs a new key. Technical failures roll the reservation back, so the same key can be retried.
- A committed key with no stored response is refused with `409` and `IDEMPOTENCY_IN_PROGRESS`. The handler does not post a second journal.

## Project documentation

- **Requirements and scope:** `docs/financial-ledger-engine-cahier-des-charges.md`
- **Technical design:** `docs/financial-ledger-engine-technical-design-document.md`

## Engineering invariants

The implementation is expected to preserve these guarantees:

1. Every posted journal is balanced.
2. No wallet can be debited below its available balance.
3. A request retry cannot post the same operation twice.
4. Reusing an idempotency key with a different payload is rejected.
5. Ledger entries cannot be silently modified or deleted.
6. A reversal is a new, traceable accounting transaction.
7. Balance projections can be rebuilt from the ledger.
8. A committed ledger transaction and its outbox event are atomic.
9. Concurrent transfers preserve all accounting invariants.

## Project status

This repository is a portfolio engineering case study. Features should be marked as implemented only when supported by code, tests, and reproducible execution instructions.

## Roadmap

- [x] Implement the core domain model and money value object.
- [x] Implement wallets, ledger accounts, and balanced journal posting.
- [x] Add idempotent credit, debit, and transfer use cases.
- [x] Add database-level concurrency protection.
- [x] Implement full reversals.
- [ ] Implement audited adjustments.
- [x] Update balance projections in the posting transaction.
- [ ] Add reconciliation and projection rebuild.
- [x] Integrate the transactional outbox and Kafka publisher.
- [x] Add integration and concurrency tests for SIM-01 through SIM-06.
- [x] Add the Kafka failure simulation (SIM-07).
- [ ] Add property-based tests and architecture tests.
- [x] Add Docker Compose for PostgreSQL and a runnable README.
- [ ] Add metrics, tracing, and the observability stack.

## Design goals

**Correctness first. Auditability by design. Reliability under retries and concurrency.**

The objective is to make financial integrity explicit in the domain model, database constraints, transaction boundaries, and automated tests—not merely an assumption in application code.
