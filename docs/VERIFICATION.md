# Verification log

Summary of automated test runs, PostgreSQL integration checks, and runtime scenarios executed against this repository. Setup and test commands live in [README.md](../README.md); design choices live in [ARCHITECTURE.md](ARCHITECTURE.md) and [decisions/](decisions/).

## JUnit test runs

On December 25, 2026, 13 policy cases (`RetryPolicyTest`) and 4 PostgreSQL recovery integration cases (`JobRecoveryIntegrationTests`) were executed through JUnit: **17 passed, 0 failed, 0 skipped**.

- The recovery cases ran via a temporary copy targeting a fresh schema in `durable_jobs` migrated through Flyway V5, with unchanged assertions; the temporary schema was removed afterward. Checked-in integration tests retain `durable_jobs_test` and require `RUN_DB_TESTS=true` with test credentials.
- Covered recovery cases: expired-lease abandonment with capped backoff, exhausted saved budget, oldest-first bounded batch selection leaving ineligible rows untouched, and whole-batch rollback after an inconsistent owner.

## Worker crash recovery

### Leases and ownership-checked completion

- Verified the claim checkpoint, lease schema, invalid lease configuration rejection, healthy 204 completion, completion after lease expiry while ownership remained current, stale completion with a mismatched attempt UUID, and stale repeated completion.
- PostgreSQL rollback check (December 25, 2026, `durable_jobs`): a temporary trigger scoped to one fresh job raised when finishing its attempt after the guarded job update. The worker logged `completion=persistence_failed`, and a separate SQL read confirmed the job stayed `RUNNING` with its claimed attempt UUID and non-null lease, and its attempt open. The trigger and function were removed.

### Runtime scenarios

Executed on December 25, 2026, using two sender JVMs on loopback ports `8080` and `8082`, `durable_jobs`, and the local reference receiver on `8081` (`durable_jobs_receiver`), with `30s` leases, `30s` recovery delay, batch size `10`, two-thread scheduling, and `2s` delivery polling for coordination. Lease expiry was observed using PostgreSQL time without changing the system clock.

| Scenario | Observed outcome |
|---|---|
| Healthy completion followed by sweep | Queued job `3db6d120-b795-4b3c-894f-96a511da55eb` finished with one attempt and stayed `SUCCEEDED` after the following recovery invocation. |
| Actual crash after receiver commit | For `de3759f8-6d4a-42b3-ac26-e8672e0c4a69`, SQL confirmed `RUNNING`/open T1, a committed receipt, and counter `13 -> 14` before force-killing worker A. Worker B abandoned T1 (`http_status` null, `LEASE_EXPIRED`), cleared ownership, kept budget `3`, and scheduled retry 5s after recovery. T2 completed with HTTP 204; one receipt and counter `14` remained. |
| Recovery wins; stale A resumes during open T2 | For `26d49ff5-aa39-4aff-9f19-1d38e5a9b07f`, A's stale completion returned `STALE` while B's T2 was open before HTTP. Job, T1, and T2 snapshots were unchanged. T2 then succeeded with one receipt and one counter increment. |
| Independent recovery in the same JVM | In the stale-completion scenario above, A's delivery thread stayed paused outside a transaction while A's own scheduled recovery committed abandonment (with B held outside transactions). |
| Completion wins after expiry | For `7e9d70f4-5541-4361-a01d-6b2cc747b57f`, completion succeeded after PostgreSQL lease expiry while ownership remained current. The subsequent sweep recovered zero jobs and left the successful attempt intact. |
| Budget one; actual crash before HTTP | For `3ab7c917-1c19-4508-ac43-a527990324df`, A saved budget `1` on claim and was force-killed before HTTP. B's scheduled recovery produced `ABANDONED` and `FAILED` with null due time and ownership, no T2, no receipt, and no counter change. |
| Overlapping recovery transactions | A's sweep locked expired fixture `e5da07bc-a9ff-4ac6-a007-bce501e4d8a3` (confirmed with `NOWAIT`). B's overlapping sweep committed zero recoveries before A committed exactly one abandonment and transition. |
| Bounded batch alongside ordinary delivery | With 11 expired fixtures, one sweep recovered 10 and left 1 `RUNNING`. While recovery paused after commit, the same JVM completed a healthy queued job; the next sweep recovered the remaining 1. |

All runtime fixtures remained as terminal history with no `QUEUED`, `RUNNING`, or `RETRY_WAIT` jobs left behind. Temporary test schemas, triggers, and overrides were cleaned up.

## Receiver idempotency

Verified on December 24, 2026, via manual HTTP and PostgreSQL checks against `tools/reference-receiver` (temporary PostgreSQL schemas were used for timeout and overlap checks):

| Check | Observed outcome |
|---|---|
| First delivery | Job UUID matched one receipt, one HTTP 204 attempt, counter `2 -> 3`, and final job status `SUCCEEDED`. |
| Exchange timeout and retry | With `20s` receiver delay, `6s` exchange timeout, `5s` initial retry delay, and `2s` poll interval, SQL showed the receipt and counter at `1` while attempt 1 was open and `RUNNING`. Receiver logged `applied` then `already-present` for the same UUID. Attempt 1 finished `RETRYABLE_FAILURE` (`EXCHANGE_TIMEOUT`, null HTTP status); attempt 2 finished HTTP 204 with one receipt, counter `0 -> 1`, and `SUCCEEDED`. |
| Concurrent duplicates | Suspending the first request after receipt insert and before commit caused the second insert to block on a PostgreSQL `transactionid` lock (`pg_blocking_pids`). After release, both returned 204 with one receipt and counter `0 -> 1`. |
| Separate submissions | Identical JSON produced two job UUIDs, two receipts, both jobs `SUCCEEDED`, and counter `3 -> 5`. |
| Invalid headers | Missing and malformed `Idempotency-Key` values each returned HTTP 400 (`Invalid request`); receipt count and counter stayed at `5`. |

## Concurrent claiming

PostgreSQL checks against two independent JVMs on loopback ports `8080` and `8082` (`durable_jobs_claim_check`, `READ COMMITTED`):

- **Claim race baseline (pre-`SKIP LOCKED`)**: B blocked behind A on the same job; A updated 1 row, B updated 0 and returned without delivery. One attempt and one receiver POST ended in `SUCCEEDED` (HTTP 204).
- **`SKIP LOCKED` verification (December 21–22, 2026)**:

| Check | Observed outcome |
|---|---|
| One-job overlap | While A held J1's selection lock, B selected nothing without HTTP. After A committed claim (`RUNNING`, budget `3`, open attempt 1) and paused before HTTP, receiver count remained `0`. Resuming produced one POST, one finished 204 attempt, and `SUCCEEDED`. |
| Capacity during HTTP | With J1 held open at the receiver (`15m` temporary timeout override), B claimed and completed J2 (`SUCCEEDED`, one 204 attempt) before J1 was released. Both finished with one POST and one 204 attempt each. |
| Native retry selection | After a real HTTP 503 scheduled `RETRY_WAIT` (budget `3`, due `+5s`), B running with `max-attempts=9` excluded the job 1µs before due time and claimed it at exact equality, preserving budget `3`. Attempt 2 returned 204; final SQL showed `SUCCEEDED` and attempts `503`, `204`. |

## Submission, execution, and retries

Core submission, delivery, and retry verification:

- **Submission and lookup**: Verified durable `POST /api/jobs` and `GET /api/jobs/{id}` across restart, validation rejection without insertion, and failed submission commit without a `202` response.
- **Webhook execution**: Verified HTTP 204 success as well as HTTP, connection, and timeout failures against a local receiver, with claim committed before outbound HTTP and completion in a separate transaction.
- **Retries and attempt history**: Verified claim committing `RUNNING`, budget `3`, and open attempt 1 before HTTP; retry boundary exclusion/equality preserving saved budget; rollback of claim on invalid attempt insert and rollback of both completion writes on deliberate fault; `503 -> 503 -> 204` across restart ending in `SUCCEEDED`; and persistent retryable failure ending in `FAILED` at the saved cap.

## Operational limits

- A crash, unexpected delivery exception, or failed completion leaves a job `RUNNING` until an eligible sweep commits recovery. Recovery requires an enabled worker process. Final-budget abandonment can mark a job `FAILED` even if the receiver already committed its effect.
- Repeat deliveries can occur after timeouts or crashes. The reference receiver limits its PostgreSQL effect to one committed application per job UUID while its receipt is retained; other receivers must handle repeat deliveries themselves (see [ADR 0005](decisions/0005-receiver-idempotency.md)).
- Controlled runtime checks do not measure throughput, latency, or fairness. `SKIP LOCKED` ordering applies only to available rows and does not guarantee global FIFO; table-level locks can still cause waits.
