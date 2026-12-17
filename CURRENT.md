# M1 and M2 handoff

M1 durable submission is accepted. M2 ships an opt-in worker for webhook delivery.

## Shipped flow

`POST /api/jobs` commits a `QUEUED` job before returning 202 with a lookup URL in `Location`. Use `GET /api/jobs/{id}` to read its current state. When enabled, `JobWorker` claims at most one job per poll, commits `RUNNING`, sends the stored payload outside the transaction, and records `SUCCEEDED` or `FAILED` in a separate transaction. See the [API contract](docs/API.md) and [execution flow](docs/ARCHITECTURE.md).

## Developer verification

- **M1 API and PostgreSQL.** A valid submission returned 202 and a matching persisted row. Lookup still worked after restart. Validation checks covered empty and nested payloads, payload size boundaries, and rejection without insertion. Lookup checks covered existing, missing, and malformed IDs. A failed submission commit returned 500 without a `Location` header and left no row.
- **M2 migration.** Applying Flyway V2 in PostgreSQL preserved an existing `QUEUED` row.
- **M2 delivery.** Manual checks against a local receiver confirmed that 204 succeeded. HTTP 500 and 503, connection refusal, and a response delayed past the deadline produced failure. The developer also checked the scheduled worker and reported that the flow worked as intended.

- **Webhook test simplification (Task 2 complete).** `WebhookClientTests` covers HTTP 204, 503, and 400, including the POST method, JSON body, and content type; a stalled response body; and a mocked connection failure. The developer reported that the tests and builds passed and the application ran successfully. Production behavior was unchanged by this test simplification.

## Operational limits

A crash after claim or a failed completion can leave a job `RUNNING` indefinitely. A timeout or failed completion commit can leave the receiver's action uncertain. The worker has no automatic retry, lease recovery, or idempotency. Multi-process claiming remains unverified.

## First M3 decision

Decide which outcomes to retry, how long to wait, and when to stop. Define the attempt history needed to record each outcome and its next job state in one transaction. The [timing and history ADR](docs/decisions/0002-m3-execution-timing-and-history.md) is Proposed.
