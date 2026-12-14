<p align="center"><img src=".github/banner.svg" width="100%" alt="LedgerFlow: a double-entry payment ledger that never double-charges" /></p>

# LedgerFlow

**A double-entry payment ledger and wallet service built with Java 21 and Spring Boot 3.**

LedgerFlow is the kind of backend that sits behind a digital wallet or a payments app. Users open wallets, deposit money, withdraw it and send it to each other. It handles the hard parts that real payment systems must get right:

- **No double charges.** Every payment request carries an `Idempotency-Key`. If the client retries after a network timeout, it gets the original result back and no money moves twice.
- **No race conditions.** Two transfers hitting the same account at the same moment are serialised with row-level locks taken in a fixed order, so balances never go wrong and deadlocks can't happen.
- **Books that always balance.** Every movement is recorded as a debit and a matching credit (double-entry). A reconciliation endpoint proves the ledger is correct at any time.
- **Auditable.** Every change is written to an append-only audit log in the same database transaction.

A test fires **1,000 random transfers from 16 threads at once** across 10 accounts and then checks that no money was created or lost, no balance went negative, and the ledger reconciles exactly.

---

## Tech stack

| Area | Technology |
|---|---|
| Language | Java 21 (records, switch expressions) |
| Framework | Spring Boot 3.5 (Web, Data JPA, Security, Validation, Actuator) |
| Database | PostgreSQL 16, schema versioned with Flyway |
| ORM | Hibernate 6 via Spring Data JPA |
| Auth | Stateless JWT (HS256, jjwt), BCrypt password hashing, role-based access (USER / ADMIN) |
| API docs | OpenAPI 3 + Swagger UI (springdoc) |
| Testing | JUnit 5, AssertJ, MockMvc, Spring Boot Test, H2 (PostgreSQL mode) |
| DevOps | Docker multi-stage build, Docker Compose, GitHub Actions CI (tests on H2 **and** real PostgreSQL) |

---

## Architecture

```mermaid
flowchart LR
    Client -->|JWT + Idempotency-Key| Filter[JwtAuthenticationFilter]
    Filter --> Controllers
    subgraph Spring Boot
      Controllers[REST controllers<br/>Auth, Accounts, Transactions, Admin]
      Controllers --> TS[TransactionService<br/>idempotency layer]
      TS --> TP[TransactionProcessor<br/>@Transactional core:<br/>lock → record → post entries → audit]
      Controllers --> AS[AccountService]
      Controllers --> RS[ReconciliationService]
      TP --> Repos[(Spring Data JPA repositories)]
      AS --> Repos
      RS --> Repos
    end
    Repos --> PG[(PostgreSQL<br/>Flyway migrations)]
```

Code is organised **by feature** (package-by-feature), not by layer:

```
src/main/java/com/atharvsinha/ledgerflow
├── auth/          register, login, JWT response
├── account/       wallets, settlement accounts, statements
├── transaction/   deposits, withdrawals, transfers, reversals, idempotency
├── ledger/        double-entry ledger entries
├── admin/         freeze/unfreeze, reversal, reconciliation, audit endpoints
├── audit/         append-only audit log
├── security/      JWT service, filter, JSON 401/403 handlers
├── config/        security, OpenAPI, typed properties, admin bootstrap
├── user/          user entity and roles
└── common/        error model (RFC 7807), pagination, currency
```

### Data model

```mermaid
erDiagram
    USERS ||--o{ ACCOUNTS : owns
    USERS ||--o{ TRANSACTIONS : initiates
    ACCOUNTS ||--o{ LEDGER_ENTRIES : has
    TRANSACTIONS ||--|{ LEDGER_ENTRIES : "posts 2 (debit + credit)"
    TRANSACTIONS |o--o| TRANSACTIONS : "reversal_of"
    USERS ||--o{ AUDIT_LOGS : performs
```

- **accounts**: `balance` is a cached running total; a database `CHECK` forbids negative balances on customer accounts. `version` enables optimistic locking as a safety net.
- **transactions**: `UNIQUE (initiated_by, idempotency_key)` enforces idempotency at the database level; `UNIQUE (reversal_of)` makes double reversal impossible.
- **ledger_entries**: immutable debit/credit legs with `balance_after` for cheap statements.
- **SYSTEM settlement accounts** (one per currency, seeded by Flyway) represent money entering or leaving the system. Deposits debit them and withdrawals credit them, so **for every currency, the sum of all balances is always exactly zero**.

---

## How money moves (one database transaction)

1. **Lock** the affected account rows with `SELECT … FOR UPDATE`, always in the same order: customer accounts sorted by id, then the settlement account. A consistent order means two transfers can never wait on each other in a cycle, so there are no deadlocks.
2. **Insert the transaction row**, which claims the idempotency key. A duplicate key fails here, before any money moves.
3. **Check funds.** If there isn't enough money, the transaction is stored as `FAILED` and HTTP 422 is returned. Replaying the same key returns the same failure.
4. **Post the double entry**: debit the source, credit the destination, and write two ledger entries.
5. **Write the audit record** in the same transaction, then commit. All of it is saved, or none of it is.

Transaction lifecycle: `PENDING → COMPLETED → REVERSED`, or `PENDING → FAILED`.

---

## Run it

### Option 1: Docker (only Docker needed)

```bash
git clone https://github.com/atharvsinhaa/LedgerFlow.git
cd LedgerFlow
docker compose up --build
```

- API: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html
- Health: http://localhost:8080/actuator/health
- Default admin: `admin@ledgerflow.dev` / `Admin@12345` (change via `.env`, see `.env.example`)

### Option 2: Local JDK + Maven

Requires Java 21, Maven 3.9+ and a PostgreSQL database (`docker compose up postgres` works).

```bash
mvn spring-boot:run
```

Configuration is read from environment variables: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION_MINUTES`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `PORT`.

### Run the tests

```bash
mvn test
```

Tests use an in-memory H2 database in PostgreSQL mode, so no Docker is needed. CI also runs the full suite against a real PostgreSQL 16.

---

## API walkthrough

```bash
# 1. Register and log in
curl -s -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"fullName":"Alice","email":"alice@example.com","password":"Password123"}'

TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"alice@example.com","password":"Password123"}' | jq -r .accessToken)

# 2. Open an INR wallet
ACCOUNT=$(curl -s -X POST localhost:8080/api/accounts -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"currency":"INR"}' | jq -r .id)

# 3. Deposit — send the same command twice: the second call is replayed, not charged again
KEY=$(uuidgen)
curl -i -X POST localhost:8080/api/transactions/deposits -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $KEY" -H 'Content-Type: application/json' \
  -d "{\"accountId\":\"$ACCOUNT\",\"amount\":1000.00}"

# 4. Statement
curl -s "localhost:8080/api/accounts/$ACCOUNT/statement?page=0&size=20" -H "Authorization: Bearer $TOKEN"
```

More requests are in [`docs/requests.http`](docs/requests.http) (runs directly in IntelliJ or the VS Code REST Client).

### Endpoints

| Method | Path | Who | Purpose |
|---|---|---|---|
| POST | `/api/auth/register` | public | Create a customer |
| POST | `/api/auth/login` | public | Get a JWT |
| GET | `/api/auth/me` | user | Current profile |
| POST | `/api/accounts` | user | Open a wallet (one per currency) |
| GET | `/api/accounts` | user | My wallets |
| GET | `/api/accounts/{id}` | user | Wallet details |
| GET | `/api/accounts/{id}/statement` | user | Paginated ledger entries |
| POST | `/api/transactions/deposits` | user | Deposit (`Idempotency-Key` required) |
| POST | `/api/transactions/withdrawals` | user | Withdraw (`Idempotency-Key` required) |
| POST | `/api/transactions/transfers` | user | Transfer (`Idempotency-Key` required) |
| GET | `/api/transactions/{id}` | user | Transaction details |
| GET | `/api/admin/accounts` | admin | All customer accounts |
| POST | `/api/admin/accounts/{id}/freeze` / `unfreeze` | admin | Block/unblock an account |
| POST | `/api/admin/transactions/{id}/reverse` | admin | Reverse a completed transaction |
| GET | `/api/admin/reconciliation` | admin | Prove the ledger balances |
| GET | `/api/admin/audit-logs` | admin | Audit trail |

Errors follow RFC 7807 (`application/problem+json`) with a stable `code`, for example:

```json
{ "type": "about:blank", "title": "Unprocessable Entity", "status": 422,
  "detail": "Cannot transfer between INR and USD accounts", "code": "CURRENCY_MISMATCH" }
```

---

## Design decisions

| Decision | Why |
|---|---|
| `BigDecimal` + `NUMERIC(19,2)` for money | Floating-point (`double`) cannot represent 0.10 exactly; money must be exact. |
| Pessimistic row locks for money movement | Payments on a busy account conflict often. Optimistic locking would cause many retries there, while a short row lock just queues them. `@Version` is kept as a safety net. |
| Fixed lock order | Prevents deadlocks between concurrent transfers in opposite directions. |
| Idempotency enforced by a DB unique constraint | Correct even with several app instances behind a load balancer. An in-memory check would not be. |
| Failed payments are stored | Gives a complete audit trail, and a retry with the same key gets the same answer. |
| Double-entry with settlement accounts | Money can't appear from nowhere. "Sum of all balances = 0" is a simple invariant to check. |
| Flyway owns the schema (`ddl-auto: none`) | Schema changes are reviewed, versioned SQL, not something Hibernate guesses at runtime. |
| Stateless JWT | No server-side sessions, so any instance can serve any request (horizontal scaling). |
| 404 instead of 403 for other users' accounts | Doesn't reveal which account ids exist. |
| Audit log in the same DB transaction | The audit trail can never disagree with the data. |

## Possible next steps

Refresh tokens and token revocation, rate limiting per user, an outbox table + Kafka for transaction events, multi-currency FX transfers, scheduled nightly reconciliation with alerting, and Testcontainers-based tests.

## License

MIT
