# ReplayShield

**Idempotent Transfer Processing and Ledger Reconciliation Engine**

ReplayShield is a Spring Boot backend that demonstrates how a payment service can remain correct when clients retry requests, two transfers touch the same accounts concurrently, or an operational balance drifts away from its ledger history.

This is deliberately **not** a generic banking CRUD project. The core of the system is built around failure handling and financial invariants:

- the same `Idempotency-Key` and payload returns the original transfer;
- reusing the key with a different payload returns `409 Conflict`;
- source and destination accounts are locked in a stable order to reduce deadlock risk;
- debit, credit, double-entry ledger rows, transfer state, and outbox event commit atomically;
- reconciliation recalculates the expected balance from the opening balance and signed ledger entries.

## Architecture

![ReplayShield architecture](docs/architecture.svg)

```mermaid
flowchart LR
    C[Banking client] -->|POST /transfers + Idempotency-Key| API[Spring Boot REST API]
    API --> I[Idempotency gate<br/>PostgreSQL advisory transaction lock<br/>SHA-256 request fingerprint]
    I --> T[Transfer orchestrator<br/>single ACID transaction]
    T --> L[Stable account locking<br/>pessimistic locks in UUID order]
    L --> V[Domain invariants<br/>currency • funds • distinct accounts]
    V --> DB[(PostgreSQL<br/>accounts • transfers<br/>ledger_entries • outbox_events)]
    DB --> O[Outbox dispatcher<br/>FOR UPDATE SKIP LOCKED]
    O --> P[Event publisher adapter]
    P --> D[Audit / notification consumer]
    R[Reconciliation API] <--> DB
    OPS[Operations] --> R
```

### Transfer request path

1. The client supplies an `Idempotency-Key`.
2. PostgreSQL takes a transaction-scoped advisory lock derived from that key.
3. ReplayShield computes a canonical SHA-256 fingerprint of the request.
4. An existing key with the same fingerprint returns the original transfer.
5. An existing key with a different fingerprint is rejected.
6. Source and destination accounts are pessimistically locked in stable UUID order.
7. The transfer, account balances, two signed ledger entries, and outbox event are committed together.
8. A scheduled outbox worker claims events with `FOR UPDATE SKIP LOCKED` and publishes them through an adapter.

## Why this project is uncommon

Most student banking projects stop at controllers, repositories, and balance updates. ReplayShield is centred on the cases that make money movement difficult:

- **retry safety:** network timeouts must not create duplicate transfers;
- **concurrency correctness:** simultaneous transfers must not overspend or deadlock unpredictably;
- **auditability:** every balance movement has an immutable signed ledger entry;
- **delivery reliability:** database state and events cannot silently diverge;
- **reconciliation:** support teams can prove whether stored balances agree with ledger history.

## Technology

- Java 21
- Spring Boot 4.1
- Spring Web MVC and Bean Validation
- Spring Data JPA
- PostgreSQL 17
- Flyway
- JUnit 5, Mockito, AssertJ
- Docker and Docker Compose
- Spring Boot Actuator

## Run locally

### Fastest path: Docker Compose

```bash
docker compose up --build
```

The API starts at `http://localhost:8080`.

Health check:

```bash
curl http://localhost:8080/actuator/health
```

### Run from the IDE

Start PostgreSQL:

```bash
docker compose up -d postgres
```

Then run `ReplayShieldApplication` from IntelliJ IDEA or VS Code, or use:

```bash
mvn spring-boot:run
```

Default local database configuration:

```text
Database: replayshield
Username: replayshield
Password: replayshield
Port:     5432
```

Environment variables can override the defaults:

```text
DB_URL
DB_USERNAME
DB_PASSWORD
PORT
```

## API walkthrough

### 1. Create two accounts

```bash
curl -X POST http://localhost:8080/api/v1/accounts \
  -H "Content-Type: application/json" \
  -d '{
    "accountNumber": "10000001",
    "currency": "CAD",
    "openingBalance": 500.00
  }'
```

```bash
curl -X POST http://localhost:8080/api/v1/accounts \
  -H "Content-Type: application/json" \
  -d '{
    "accountNumber": "10000002",
    "currency": "CAD",
    "openingBalance": 100.00
  }'
```

Copy the returned account IDs.

### 2. Submit a transfer

```bash
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: rent-split-2026-07" \
  -d '{
    "sourceAccountId": "SOURCE_ACCOUNT_UUID",
    "destinationAccountId": "DESTINATION_ACCOUNT_UUID",
    "amount": 70.00,
    "currency": "CAD",
    "reference": "Rent split"
  }'
```

The first response has:

```json
{
  "status": "COMPLETED",
  "replayed": false
}
```

Send the identical request again with the same key. ReplayShield returns the original transfer with:

```json
{
  "status": "COMPLETED",
  "replayed": true
}
```

Change the amount but reuse the same key. The API returns `409 Conflict` because the request fingerprint no longer matches.

### 3. Reconcile an account

```bash
curl http://localhost:8080/api/v1/reconciliation/accounts/ACCOUNT_UUID
```

Example response:

```json
{
  "openingBalance": 500.00,
  "ledgerMovement": -70.00,
  "expectedBalance": 430.00,
  "storedBalance": 430.00,
  "drift": 0.00,
  "ledgerEntryCount": 1,
  "consistent": true
}
```

## API summary

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/api/v1/accounts` | Open a demo account |
| `GET` | `/api/v1/accounts/{id}` | Read the account balance |
| `POST` | `/api/v1/transfers` | Execute or safely replay a transfer |
| `GET` | `/api/v1/transfers/{id}` | Retrieve a transfer |
| `GET` | `/api/v1/reconciliation/accounts/{id}` | Compare balance with ledger-derived expectation |
| `GET` | `/actuator/health` | Health check |

## Correctness invariants

ReplayShield is designed around explicit invariants rather than controller-level happy paths:

```text
source account != destination account
transfer amount > 0
source currency == destination currency == request currency
source balance >= transfer amount
debit signed amount + credit signed amount == 0
stored balance == opening balance + sum(ledger signed amounts)
one idempotency key identifies one canonical request payload
```

The transfer method is transactional. Any failure while updating balances, creating ledger entries, or writing the outbox event rolls back the entire operation.

## Important implementation choices

### PostgreSQL advisory transaction lock

Requests sharing one idempotency key are serialized using:

```sql
select pg_advisory_xact_lock(hashtextextended(?, 0));
```

The lock is released automatically when the database transaction commits or rolls back. This avoids a race where two identical requests both check for an existing transfer before either inserts it.

### Stable account lock ordering

Two transfer requests can touch the same pair of accounts in opposite directions. ReplayShield locks the lower UUID first and the higher UUID second, regardless of transfer direction. Stable ordering makes circular waits less likely and gives the locking rule a deterministic explanation.

### Double-entry-style signed ledger

Each transfer creates:

```text
source account:      -70.00 DEBIT
destination account: +70.00 CREDIT
--------------------------------
net movement:          0.00
```

The account table is optimized for current balance reads, while the ledger preserves the movement history needed for audit and reconciliation.

### Transactional outbox

The transfer completion event is inserted in the same database transaction as the money movement. A separate scheduled dispatcher claims pending rows with `FOR UPDATE SKIP LOCKED`. The default publisher logs events, while the `DomainEventPublisher` interface is ready for a Kafka adapter without changing transfer logic.

## Project structure

```text
ReplayShield/
├── docs/
│   ├── architecture.dot
│   ├── architecture.png
│   └── architecture.svg
├── src/main/java/com/aritro/replayshield/
│   ├── account/          Account entity, API and locking repository
│   ├── transfer/         Idempotent transfer orchestration
│   ├── ledger/           Signed immutable ledger entries
│   ├── outbox/           Transactional outbox and dispatcher
│   ├── reconciliation/   Balance-versus-ledger verification
│   ├── support/          Advisory locking and request fingerprinting
│   └── error/            Problem Details exception mapping
├── src/main/resources/
│   ├── db/migration/     Flyway schema
│   └── application.yml
├── src/test/             Unit tests for replay, conflict and reconciliation
├── compose.yaml
├── Dockerfile
└── pom.xml
```

## Tests

```bash
mvn test
```

The included tests cover:

- canonical request fingerprinting;
- safe replay of the original transfer;
- rejection of an idempotency-key payload mismatch;
- balanced ledger creation and balance updates;
- zero-drift reconciliation.

A strong next test is a Testcontainers concurrency test that fires many requests with the same idempotency key and verifies that only one transfer and one debit are committed.

## Suggested follow-up work

1. Add a Kafka implementation of `DomainEventPublisher`.
2. Add Testcontainers concurrency and rollback tests against PostgreSQL.
3. Add OAuth2 resource-server security and account-level authorization.
4. Add transfer limits and rule-based fraud holds.
5. Add OpenTelemetry traces and Micrometer dashboards.
6. Add a scheduled fleet-wide reconciliation job that raises an event only for non-zero drift.

## Resume-ready description

**ReplayShield — Idempotent Transfer & Ledger Reconciliation Engine**  
*Java, Spring Boot, PostgreSQL, Spring Data JPA, Flyway, JUnit, Mockito, Docker*

- Built a Spring Boot REST service that prevents duplicate money movement by serializing identical requests with PostgreSQL advisory transaction locks and validating SHA-256 request fingerprints.
- Implemented concurrency-safe transfers with deterministic pessimistic account locking, atomic debit/credit updates, balanced ledger entries, and a transactional outbox in one ACID transaction.
- Developed a reconciliation API that derives expected balances from opening balances and signed ledger history, with unit tests covering safe replay, payload conflicts, ledger posting, and balance consistency.

## Interview discussion points

Be ready to explain:

- why a unique database constraint alone does not provide a clean idempotent response under concurrent requests;
- why the request payload must be fingerprinted instead of trusting only the key;
- why accounts are locked in a stable order;
- why current balances and ledger entries are both stored;
- how the outbox closes the database-to-message-broker consistency gap;
- how you would replace the logging publisher with Kafka;
- which failure modes still require integration and load testing.
