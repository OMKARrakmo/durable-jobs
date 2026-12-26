# Durable Jobs

A **Java 21 / Spring Boot** durable webhook delivery system backed solely by **PostgreSQL**—no Redis, Kafka, or external broker required.

It solves the problem of reliably delivering webhooks across process crashes, slow downstream receivers, and multiple competing workers, using PostgreSQL row-level locking (`FOR UPDATE SKIP LOCKED`), attempt-level fencing tokens, and receiver-side idempotency.

**Stack:** Java 21 · Spring Boot · Spring Data JPA · PostgreSQL · Flyway · Maven

[Architecture](#architecture) · [Job Lifecycle](#job-lifecycle) · [Key Decisions](#key-engineering-decisions) · [Quick Demo](#quick-demo) · [Testing](#testing--verification) · [Limitations](#known-limitations) · [Docs](#documentation--adrs)

---

## Architecture

Each enabled worker process runs two independent `@Scheduled` loops on a 2-thread `ThreadPoolTaskScheduler`—isolating external HTTP I/O from database crash recovery.

```mermaid
flowchart LR
    Client([API Client]) -->|"POST /api/jobs<br/>GET /api/jobs/:id/attempts"| API[Spring Boot API]
    API -->|"Insert / Query"| DB[("PostgreSQL<br/>jobs + job_attempts")]

    subgraph Worker["Worker JVM — Independent @Scheduled Threads"]
        direction TB
        Poller["Delivery Poller<br/>250ms delay"]
        Sweeper["Recovery Sweeper<br/>30s delay"]
    end

    DB -->|"1. Claim via SKIP LOCKED<br/>Short TX"| Poller
    Poller -->|"2. HTTP POST + Idempotency-Key<br/>6s timeout, outside DB TX"| Receiver["Webhook Receiver<br/>Idempotent Receipt Store"]
    Poller -->|"3. Guarded UPDATE<br/>by current_attempt_id (Short TX)"| DB

    DB <-->|"Sweep expired leases<br/>SKIP LOCKED -> ABANDONED"| Sweeper
```

---

## Job Lifecycle

```mermaid
---
config:
  layout: dagre
---
stateDiagram
  direction TB
  [*] --> QUEUED:POST /api/jobs
  QUEUED --> RUNNING:Worker claims<br>(lease + attempt UUID)
  RUNNING --> SUCCEEDED:HTTP 2xx<br>(guarded UPDATE)
  RUNNING --> RETRY_WAIT:Retryable error or<br>lease expired -> ABANDONED<br>(budget left)
  RUNNING --> FAILED:Non-retryable error or<br>budget exhausted
  RETRY_WAIT --> RUNNING:Due retry claimed<br>(new lease + attempt)
  SUCCEEDED --> [*]
  FAILED --> [*]
```

---

## Key Engineering Decisions

| Decision | Mechanism | Why it matters |
|---|---|---|
| **Concurrent claiming** | `LIMIT 1 FOR UPDATE SKIP LOCKED` over partial indexes ([ADR 0004](docs/decisions/0004-skip-locked-claiming.md)) | Multiple workers claim distinct jobs without blocking behind locked rows. |
| **HTTP outside DB transactions** | Separate short claim and completion TXs; `6s` HTTP call runs outside `@Transactional` ([ADR 0003](docs/decisions/0003-execution-transaction-boundaries.md)) | Slow downstream receivers never hold HikariCP connections open. |
| **Fenced completion** | Single guarded `UPDATE` matching `(id, status = 'RUNNING', current_attempt_id)` ([ADR 0003](docs/decisions/0003-execution-transaction-boundaries.md)) | No separate `SELECT FOR UPDATE`; late workers see `0` rows updated and return `STALE` instead of overwriting newer state. |
| **Lease-based crash recovery** | `30s` fixed lease `> 6s` HTTP deadline + independent sweeper batch (`10` max, `SKIP LOCKED`) ([ADR 0006](docs/decisions/0006-bounded-worker-crash-recovery.md)) | Avoids heartbeats and leader election while reclaiming crashed workers' jobs. |
| **At-least-once + idempotency** | Stable job UUID sent as `Idempotency-Key` (`attempt_id` changes per retry); receipt table in receiver DB ([ADR 0005](docs/decisions/0005-receiver-idempotency.md)) | Deduplicates retries caused by timeouts or crashes across PostgreSQL commits. |

---

## Quick Demo

> First-time setup? Expand **[Local PostgreSQL setup](#local-postgresql-setup)** below to create `durable_jobs`, `durable_jobs_receiver`, and environment variables (`DB_USER`, `DB_PASSWORD`, `RECEIVER_DB_USER`, `RECEIVER_DB_PASSWORD`).

Run from the project root in PowerShell:

1. **Start the reference receiver (Terminal 1)** — listens on `127.0.0.1:8081`:
   ```powershell
   .\mvnw.cmd -f tools/reference-receiver/pom.xml spring-boot:run
   ```

2. **Start `durable-jobs` with the worker enabled (Terminal 2)** — listens on `127.0.0.1:8080`:
   ```powershell
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--durable-jobs.worker.enabled=true"
   ```

3. **Submit a job & inspect its timeline (Terminal 3):**
   ```powershell
   curl.exe -i -X POST http://127.0.0.1:8080/api/jobs `
     -H "Content-Type: application/json" `
     -d '{\"payload\":{\"event\":\"order.created\",\"orderId\":\"123\"}}'
   ```
    * Expect `202 Accepted` with `Location: /api/jobs/<id>` and `"status":"QUEUED"`.
    * Terminal 1 logs `Webhook eventId=<id> effect=applied`.
    * Check final status: `curl.exe http://127.0.0.1:8080/api/jobs/<id>` → `"status":"SUCCEEDED"`.
    * Inspect attempt history: `curl.exe http://127.0.0.1:8080/api/jobs/<id>/attempts` (see [API contract](docs/API.md#attempt-history)).

**Reproduce a timeout + idempotent retry:** Restart Terminal 1 with a 20s artificial delay (exceeding the 6s exchange timeout):
```powershell
.\mvnw.cmd -f tools/reference-receiver/pom.xml spring-boot:run "-Dspring-boot.run.arguments=--reference-receiver.demo.response-delay=20s"
```

---

<details>
<summary><strong>Local PostgreSQL setup (first-time)</strong></summary>

Open `pom.xml` with **JDK 21**. In `psql` as an administrator, create the role and both databases once:

```sql
CREATE ROLE durable_jobs_local LOGIN;
\password durable_jobs_local
CREATE DATABASE durable_jobs OWNER durable_jobs_local;
CREATE DATABASE durable_jobs_receiver OWNER durable_jobs_local;
```

Set `DB_USER=durable_jobs_local` and `DB_PASSWORD` in your terminal or IntelliJ run configuration (the app does not auto-load `.env` files; see [.env.example](.env.example)). For the receiver terminal, set:

```powershell
$env:RECEIVER_DB_URL = 'jdbc:postgresql://localhost:5432/durable_jobs_receiver'
$env:RECEIVER_DB_USER = 'durable_jobs_local'
$env:RECEIVER_DB_PASSWORD = '<your-password>'
```

Verify compilation with `.\mvnw.cmd -DskipTests compile`. The worker is disabled by default (`--durable-jobs.worker.enabled=false`).

</details>

---

<details>
<summary><strong>Shipped settings (application.properties)</strong></summary>

| Setting | Shipped value |
|---|---|
| HTTP listener | `127.0.0.1:8080` |
| `DB_URL` fallback | `jdbc:postgresql://localhost:5432/durable_jobs` |
| `DB_USER` / `DB_PASSWORD` | Required; no default |
| `durable-jobs.webhook.receiver-url` | `http://127.0.0.1:8081/webhook` |
| `durable-jobs.webhook.connect-timeout` / `exchange-timeout` | `3s` / `6s` |
| `durable-jobs.worker.enabled` | `false` |
| `durable-jobs.worker.poll-delay` | `250ms` fixed delay after each poll finishes |
| `durable-jobs.worker.lease-duration` | `30s` (must exceed exchange timeout) |
| `durable-jobs.recovery.sweep-interval` / `batch-size` | `30s` fixed delay / `10` jobs max |
| `spring.threads.virtual.enabled` | `false` (retains 2-thread `ThreadPoolTaskScheduler`) |
| `spring.task.scheduling.pool.size` | `2` (`durable-jobs-scheduler-`) |
| `durable-jobs.retry.max-attempts` | `3` total attempts (saved on first claim) |
| `durable-jobs.retry.initial-delay` / `max-delay` | `5s` / `60s` (exponential backoff) |

Each process executes at most one delivery attempt per poll (`250ms` delay), bounding a single process to ~4 attempts/sec under continuous backlog when processing time is negligible. Flyway is enabled, Hibernate validates mappings, and `open-in-view` is disabled.

</details>

---

## Testing & Verification

See [docs/VERIFICATION.md](docs/VERIFICATION.md) for recorded verification evidence and operational limits.

### Unit tests (no PostgreSQL required)
```powershell
.\mvnw.cmd "-Dtest=RetryPolicyTest,WebhookClientTests" test
```
* **`RetryPolicyTest`**: Delivery/abandonment decisions, saved attempt budget, capped exponential backoff.
* **`WebhookClientTests`**: HTTP status mapping (`204`/`503`/`400`), headers, and connection failures against a local loopback `HttpServer`.

---

### PostgreSQL integration tests
Opt-in via `RUN_DB_TESTS=true` against a dedicated `durable_jobs_test` database (`TEST_DB_USER`, `TEST_DB_PASSWORD`):
```powershell
.\mvnw.cmd "-Dtest=JobRepositoryIntegrationTests,JobClaimConcurrencyIntegrationTests,JobCompletionIntegrationTests,JobRecoveryIntegrationTests" test
```
* **`JobRepositoryIntegrationTests`**: JSONB payload persistence and reload.
* **`JobClaimConcurrencyIntegrationTests`**: Worker B skips a row locked by Worker A and claims the next eligible job.
* **`JobCompletionIntegrationTests`**: Stale completion returns `STALE` and leaves the open attempt untouched.
* **`JobRecoveryIntegrationTests`**: Expired-lease recovery with backoff, exhausted budget → `FAILED`, oldest-first bounded batching, and atomic rollback on missing owner attempt.

---

## Known Limitations

* **Polling latency:** Uses fixed-delay polling (`250ms`) rather than `LISTEN/NOTIFY`, trading sub-100ms dispatch for simplicity.
* **Fixed leases only:** Designed for short, bounded HTTP webhooks; long-running jobs would require heartbeat lease renewal.
* **Single synchronous delivery per poll:** Each worker process executes one HTTP attempt per poll cycle; scaling throughput currently requires running additional worker processes.

---

## Future Improvements

* **Operational metrics:** Export Micrometer/Prometheus metrics for:
    * Queue depth (`QUEUED` / `RETRY_WAIT`)
    * Oldest eligible job age
    * Job execution latency
    * Retry rate
    * Worker utilization
    * Terminal failure rate
* **Submission idempotency:** Support client-supplied idempotency keys on `POST /api/jobs` to deduplicate repeated submissions.
* **Dead-letter replay:** Add an operational endpoint to inspect and manually requeue `FAILED` jobs after downstream outages are resolved.

---

## Documentation & ADRs

* [API Contract](docs/API.md) · [Architecture](docs/ARCHITECTURE.md) · [Verification Log](docs/VERIFICATION.md)
* [ADR 0001 — PostgreSQL as queue](docs/decisions/0001-postgresql-as-queue.md)
* [ADR 0002 — Execution timing and attempt history](docs/decisions/0002-execution-timing-and-history.md)
* [ADR 0003 — Execution transaction boundaries](docs/decisions/0003-execution-transaction-boundaries.md)
* [ADR 0004 — PostgreSQL SKIP LOCKED claiming](docs/decisions/0004-skip-locked-claiming.md)
* [ADR 0005 — Receiver idempotency by job UUID](docs/decisions/0005-receiver-idempotency.md)
* [ADR 0006 — Bounded worker crash recovery](docs/decisions/0006-bounded-worker-crash-recovery.md)