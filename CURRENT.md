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

A crash after claim or a failed completion can leave a job `RUNNING` indefinitely. A timeout or failed completion commit can leave the receiver's action uncertain. The worker has no automatic retry, lease recovery, or idempotency. Multi-process claiming remains unverified.

## M3 Task 3: retry policy and configuration

Task 3 is complete. `RetryPolicy.decide` returns a job status and optional due time from a `JobAttemptOutcome`, one-based attempt number, per-job total attempt budget, and finish time. Success returns `SUCCEEDED`, including on the final attempt. Permanent failure and exhausted retryable failure return `FAILED`. A retryable failure with budget remaining returns `RETRY_WAIT`, due at the supplied finish time plus capped exponential backoff. Terminal decisions have no due time.

`RetryProperties` binds `durable-jobs.retry.max-attempts`, `initial-delay`, and `max-delay`, with defaults of 3 total attempts, 5 seconds, and 60 seconds. It requires at least one attempt, a positive initial delay, and a maximum delay at least as large as the initial delay. `DurableJobsApplication` registers these properties and a UTC `Clock` bean. The worker does not yet call the policy.

**Developer verification:** The developer reported that the retry policy and configuration are manually verified. No automated tests or permanent verification harness were added for this task.

## Pending: M3 Task 4 execution integration

M3 Task 4 remains pending: freeze the configured total attempt budget on first claim, sample the UTC clock at execution boundaries, and integrate retry scheduling and attempt completion with job state persistence. Follow the accepted persistence design in the [timing and history ADR](docs/decisions/0002-m3-execution-timing-and-history.md) and the transaction boundaries in [ADR 0003](docs/decisions/0003-m2-execution-transaction-boundaries.md). Task 3 completion does not establish end-to-end retry or PostgreSQL completion guarantees.
