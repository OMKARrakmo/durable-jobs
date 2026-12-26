# Durable Jobs

A Java 21 / Spring Boot project for durable webhook delivery. It implements submission, lookup, retry scheduling, and attempt history. Each enabled process has independent synchronous delivery and recovery schedules. Independent processes share PostgreSQL for claiming work. Bounded worker crash recovery is implemented; verification evidence is recorded in CURRENT.md. See [CURRENT.md](CURRENT.md) for status and operational limits.

## Quick demo

Prerequisites: `durable_jobs` and `durable_jobs_receiver` exist in local PostgreSQL, and `DB_USER`, `DB_PASSWORD`, `RECEIVER_DB_USER`, and `RECEIVER_DB_PASSWORD` are set in the terminals running each app (see [Run locally](#run-locally) for first-time setup). Run all commands from the project root in PowerShell.

1. Start the reference receiver (Terminal 1):

   ```powershell
   .\mvnw.cmd -f tools/reference-receiver/pom.xml spring-boot:run
   ```

   Wait until it listens on `127.0.0.1:8081`.

2. Start `durable-jobs` with the worker enabled (Terminal 2):

   ```powershell
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--durable-jobs.worker.enabled=true --durable-jobs.worker.poll-delay=2s"
   ```

   Wait until it listens on `127.0.0.1:8080`.

3. Submit a job (Terminal 3):

   ```powershell
   curl.exe -i -X POST http://127.0.0.1:8080/api/jobs -H "Content-Type: application/json" -d '{\"payload\":{\"event\":\"order.created\",\"orderId\":\"123\"}}'
   ```

   Expect `202` with a `Location: /api/jobs/<id>` header and JSON showing `"status":"QUEUED"`. Within a couple of seconds, Terminal 1 logs `Webhook eventId=<id> effect=applied`. Confirm completion with `curl.exe http://127.0.0.1:8080/api/jobs/<id>` and expect `"status":"SUCCEEDED"`; query `GET /api/jobs/<id>/attempts` to inspect the recorded [attempt history](docs/API.md#attempt-history).

## Run locally

Open pom.xml in IntelliJ as a Maven project with JDK 21. Use locally installed PostgreSQL. In psql as an administrator, create the development database/role once:

```sql
CREATE ROLE durable_jobs_local LOGIN;
\password durable_jobs_local
CREATE DATABASE durable_jobs OWNER durable_jobs_local;
```

In the launching environment or IntelliJ run configuration, set `DB_USER=durable_jobs_local` and set `DB_PASSWORD` to the password you chose for that role. Both are required. Set `DB_URL` if your database address differs from the default below. The [.env.example](.env.example) selects the role above. The application does not automatically load .env files, so creating .env alone does not configure the app.

From the project root in PowerShell, run `.\mvnw.cmd -DskipTests compile` and look for `BUILD SUCCESS`. The worker is disabled by default. For a submission and lookup check, start the app with the worker explicitly disabled.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--durable-jobs.worker.enabled=false"
```

In IntelliJ, put `--durable-jobs.worker.enabled=false` in Program arguments for the same setup. The app listens on `127.0.0.1:8080`. A [valid submission](docs/API.md#submission) returns `202` with a `Location` header. With the worker disabled, a GET to that location returns the same job in `QUEUED`.

### Run the local reference receiver

Create its separate database in psql as an administrator. The example reuses the development role created above.

```sql
CREATE DATABASE durable_jobs_receiver OWNER durable_jobs_local;
```

In a separate PowerShell terminal, set `RECEIVER_DB_PASSWORD` to the development role's password in the environment. From the project root, run:

```powershell
$env:RECEIVER_DB_URL = 'jdbc:postgresql://localhost:5432/durable_jobs_receiver'
$env:RECEIVER_DB_USER = 'durable_jobs_local'
.\mvnw.cmd -f tools/reference-receiver/pom.xml spring-boot:run
```

Wait for the receiver to listen on `127.0.0.1:8081`. Restart the sender with the worker enabled.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--durable-jobs.worker.enabled=true --durable-jobs.worker.poll-delay=2s"
```

Submit a job and look for its UUID with `effect=applied` in the receiver log. Look up the job and expect `SUCCEEDED`. See the [webhook contract](docs/API.md#webhook-delivery).

The receiver's `reference-receiver.demo.response-delay` defaults to `0s`. To reproduce an exchange timeout after the receiver commits, restart the receiver with a `20s` delay. The sender's default exchange timeout is `6s`.

```powershell
.\mvnw.cmd -f tools/reference-receiver/pom.xml spring-boot:run "-Dspring-boot.run.arguments=--reference-receiver.demo.response-delay=20s"
```

## Shipped settings

These values are from [application.properties](src/main/resources/application.properties). The startup commands above override the worker settings for that run.

| Setting | Shipped value |
|---|---|
| HTTP listener | 127.0.0.1:8080 |
| DB_URL fallback | jdbc:postgresql://localhost:5432/durable_jobs |
| DB_USER | Required; no default |
| DB_PASSWORD | Required; no default |
| durable-jobs.webhook.receiver-url | http://127.0.0.1:8081/webhook |
| durable-jobs.webhook.connect-timeout | 3s |
| durable-jobs.webhook.exchange-timeout | 6s |
| durable-jobs.worker.enabled | false |
| durable-jobs.worker.poll-delay | 10s fixed delay after each poll finishes |
| durable-jobs.worker.lease-duration | 30s, greater than the exchange timeout |
| durable-jobs.recovery.sweep-interval | 30s fixed delay after each sweep finishes; positive duration |
| durable-jobs.recovery.batch-size | 10 jobs maximum per sweep; positive integer |
| spring.threads.virtual.enabled | false |
| spring.task.scheduling.pool.size | 2 |
| spring.task.scheduling.thread-name-prefix | durable-jobs-scheduler- |
| durable-jobs.retry.max-attempts | 3 total attempts, saved on first claim |
| durable-jobs.retry.initial-delay | 5s |
| durable-jobs.retry.max-delay | 60s |

Each process executes at most one delivery attempt per poll, then waits ten seconds before polling again. Under continuous backlog, this allows approximately six attempts per minute per process when processing time is negligible; slower deliveries reduce that rate. Retry attempts also use this capacity. This is a consequence of the configuration, not a measured throughput result.

Recovery processes one bounded batch independently of delivery on Boot's two-thread `ThreadPoolTaskScheduler`. Both loops require `durable-jobs.worker.enabled=true`. Retain `spring.threads.virtual.enabled=false`; enabling virtual threads selects a different scheduler where the pool-size setting does not apply. See [recovery architecture](docs/ARCHITECTURE.md#recovery-transaction).

The exchange timeout bounds the exchange, including connection time and response-body consumption. Flyway is enabled, Hibernate validates mappings, and open-in-view is disabled. SQL printing is disabled. Hibernate and PostgreSQL logging use `WARN`; Spring ORM/JPA and transaction logging use `INFO`.

## Tests

### Without PostgreSQL

| Test class | What it covers |
|---|---|
| `RetryPolicyTest` | Delivery and abandonment decisions, saved attempt budget, and capped exponential backoff. |
| `WebhookClientTests` | HTTP status mapping (204/503/400) and request headers via a local loopback `HttpServer`, plus connection failures. |

Run both classes without PostgreSQL:

```powershell
.\mvnw.cmd "-Dtest=RetryPolicyTest,WebhookClientTests" test
```

### PostgreSQL integration tests

These tests are opt-in with `RUN_DB_TESTS=true` and run against `durable_jobs_test` on `localhost:5432`. Set `TEST_DB_USER` and `TEST_DB_PASSWORD`; `JobRepositoryIntegrationTests`, `JobCompletionIntegrationTests`, and `JobRecoveryIntegrationTests` require `TEST_DB_USER` explicitly, while `JobClaimConcurrencyIntegrationTests` falls back to `postgres` when unset. The three service integration tests delete fixture tables between cases, so use the separate test database and stop other applications using it. Flyway migrations remain applied after the tests.

| Test class | What it covers |
|---|---|
| `JobRepositoryIntegrationTests` | Persisting and reloading a job with a JSON object payload in `durable_jobs_test` (rolled back after the test). |
| `JobClaimConcurrencyIntegrationTests` | Worker B skipping a row locked by worker A and claiming the next eligible job. |
| `JobCompletionIntegrationTests` | Stale completion leaving the open attempt unchanged. |
| `JobRecoveryIntegrationTests` | Expired-lease recovery with backoff, exhausted saved budget, oldest-first bounded batch selection, and whole-batch rollback on a missing owner attempt. |

With `RUN_DB_TESTS=true`, `TEST_DB_USER`, and `TEST_DB_PASSWORD` set, run one or all four database test classes:

```powershell
.\mvnw.cmd "-Dtest=JobRepositoryIntegrationTests,JobClaimConcurrencyIntegrationTests,JobCompletionIntegrationTests,JobRecoveryIntegrationTests" test
```

With `RUN_DB_TESTS` unset, database integration tests are skipped; a skipped class is not verification.

## Documentation

- [Working agreement](AGENTS.md)
- [API](docs/API.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [0001 Storage decision: PostgreSQL as queue](docs/decisions/0001-postgresql-as-queue.md)
- [0002 M3 execution timing and history](docs/decisions/0002-m3-execution-timing-and-history.md)
- [0003 M2 execution transaction boundaries](docs/decisions/0003-m2-execution-transaction-boundaries.md)
- [0004 M4 PostgreSQL SKIP LOCKED claiming](docs/decisions/0004-m4-skip-locked-claiming.md)
- [0005 Receiver idempotency by job UUID](docs/decisions/0005-receiver-idempotency.md)
- [0006 Bounded worker crash recovery](docs/decisions/0006-bounded-worker-crash-recovery.md)
