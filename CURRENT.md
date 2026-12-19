# Current project status

## M1: durable submission

M1 is accepted. `POST /api/jobs` commits a `QUEUED` job before returning 202 with a lookup URL in `Location`. Use `GET /api/jobs/{id}` to read its current state. See the [API contract](docs/API.md).

**Developer verification:** A valid submission returned 202 and a matching persisted row. Lookup still worked after restart. Validation checks covered empty and nested payloads, payload size boundaries, and rejection without insertion. Lookup checks covered existing, missing, and malformed IDs. A failed submission commit returned 500 without a `Location` header and left no row.

## M2: execute one webhook

M2 ships an opt-in worker. When enabled, `JobWorker` claims at most one job per poll, commits `RUNNING`, sends the stored payload outside the transaction, and records `SUCCEEDED` or `FAILED` in a separate transaction. See the [execution flow](docs/ARCHITECTURE.md).

**Developer verification:**

- Applying Flyway V2 in PostgreSQL preserved an existing `QUEUED` row.
- Manual checks against a local receiver confirmed that 204 succeeded. HTTP 500 and 503, connection refusal, and a response delayed past the deadline produced failure. The developer also checked the scheduled worker and reported that the flow worked as intended.

### Webhook test simplification

This task is complete. `WebhookClientTests` covers HTTP 204, 503, and 400, including the POST method, JSON body, and content type; a stalled response body; and a mocked connection failure. Production behavior was unchanged by this test simplification.

**Developer verification:** The developer reported that the tests and builds passed and the application ran successfully.

### Worker operational limits

A crash after claim or a failed completion can leave a job `RUNNING` indefinitely. A timeout or failed completion commit can leave the receiver's action uncertain. The worker has no lease recovery or idempotency. Multi-process claiming remains unverified. Retry integration and its verification status are described under M3 below.

## M3 Task 3: retry policy and configuration

Task 3 is complete. `RetryPolicy.decide` returns a job status and optional due time from a `JobAttemptOutcome`, one-based attempt number, per-job total attempt budget, and finish time. Success returns `SUCCEEDED`, including on the final attempt. Permanent failure and exhausted retryable failure return `FAILED`. A retryable failure with budget remaining returns `RETRY_WAIT`, due at the supplied finish time plus capped exponential backoff. Terminal decisions have no due time.

`RetryProperties` binds `durable-jobs.retry.max-attempts`, `initial-delay`, and `max-delay`, with defaults of 3 total attempts, 5 seconds, and 60 seconds. It requires at least one attempt, a positive initial delay, and a maximum delay at least as large as the initial delay. `DurableJobsApplication` registers these properties and a UTC `Clock` bean.

**Developer verification:** The developer reported that the retry policy and configuration are manually verified. No automated tests or permanent verification harness were added for this task.

## M3 Task 4: implementation and requested manual checks complete

`JobExecutionService.claimNext` now passes one microsecond-truncated UTC time to JPQL candidate selection and the guarded claim update. It requests at most one candidate, ordered by `createdAt` for `QUEUED` jobs or `nextAttemptAt` for due `RETRY_WAIT` jobs, then ID. A successful update sets `RUNNING`, clears the due time, and saves the configured total attempt budget only when no budget is saved. The service reloads that budget, derives the next one-based number from attempt rows, and inserts an open attempt in the same transaction. `ClaimedJob` carries the job ID, payload, attempt ID, attempt number, and saved budget. A rejected update returns empty before attempt insertion.

After the claim proxy returns, the nontransactional worker delivers once, immediately samples the UTC clock, and calls completion separately. Completion uses the existing `RetryPolicy` with the claimed attempt number and saved budget. It updates the exact open attempt first, then the `RUNNING` job, using guarded JPQL updates in one transaction. A rejected guard throws so earlier writes roll back. Finish and due times are truncated to microseconds. The worker logs the decision only after completion returns successfully; completion failure ends the poll without replaying HTTP. The [architecture](docs/ARCHITECTURE.md) owns the execution flow and failure boundaries.

**Developer verification of the claim slice:** Compilation and worker-disabled startup succeeded against `durable_jobs_claim_check`. Debugger and PostgreSQL checks confirmed a queued claim committed `RUNNING`, budget 3, and one open attempt before HTTP; a waiting job one microsecond after the captured time was excluded; one due exactly at that time was claimed while preserving saved budget 2; a rejected guarded update created no attempt; and an invalid attempt-number insert rolled back an already-executed job update. The temporary insert fault was restored after the verification-branch exercise.

**Developer verification of completion:** The developer reported a successful build and ran the integration against a temporary loopback JShell receiver and the separate database. A 503 committed `RETRY_WAIT` with a due time and a finished attempt recording `RETRYABLE_FAILURE`, HTTP 503, and `HTTP_STATUS`. A subsequent poll after the due time received 204 and committed `SUCCEEDED`, cleared the due time, preserved budget 3, and left exactly two finished attempts. For a fresh job on a verification branch, a temporary exception after both completion updates returned 1 rolled back both writes: the job remained `RUNNING` with its saved budget and one open attempt, with all result fields null. The receiver saw one request for that check; completion failure did not replay HTTP. The developer restored the return statement and returned to `main`; source inspection confirmed both intentional faults are absent. No automated tests or permanent verification harness were added.

**Operational settings and next decision:** The developer's current `application.properties` edits enable the worker with a one-hour poll delay. Disable it explicitly during setup; override the delay when faster polling is needed. The requested Task 4 checks are complete; the next step is developer Git review and a decision on committing. M3 milestone acceptance and the developer ownership exercise remain separate work.
