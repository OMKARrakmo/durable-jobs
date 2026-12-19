# Current project status

## M1: durable submission

M1 is accepted. `POST /api/jobs` commits a `QUEUED` job before returning 202 with a lookup URL in `Location`. Use `GET /api/jobs/{id}` to read its current state. See the [API contract](docs/API.md).

**Developer verification:** A valid submission returned 202 and a matching persisted row. Lookup still worked after restart. Validation checks covered empty and nested payloads, payload size boundaries, and rejection without insertion. Lookup checks covered existing, missing, and malformed IDs. A failed submission commit returned 500 without a `Location` header and left no row.

## M2: execute one webhook

M2 introduced a configurable scheduled worker with separate claim and completion transactions around webhook delivery. The current worker flow includes M3 retries and attempt history. See [architecture](docs/ARCHITECTURE.md) and [startup settings](README.md#shipped-settings).

**Developer verification:**

- Applying Flyway V2 in PostgreSQL preserved an existing `QUEUED` row.
- Manual checks against a local receiver confirmed that 204 succeeded. HTTP 500 and 503, connection refusal, and a response delayed past the deadline produced failure. The developer also checked the scheduled worker and reported that the flow worked as intended.
- `WebhookClientTests` covers 204, 503, and 400 responses, request method and body, content type, a stalled response body, and a mocked connection failure. The developer reported passing tests and builds and a successful application run after simplifying those tests.

## M3: retries and attempt history

M3 is accepted for one worker based on developer verification. Claim freezes the total attempt budget on first execution and creates an open attempt. Completion saves the observed attempt result and the next job state together. See the [execution flow](docs/ARCHITECTURE.md) and the [timing and persistence decision](docs/decisions/0002-m3-execution-timing-and-history.md).

### Developer verification

- **Retry policy and setup.** The developer reported manually verifying `RetryPolicy` and its configuration in Task 3. In Task 4, the developer reported a successful build and worker-disabled startup against the separate PostgreSQL database `durable_jobs_claim_check`.
- **Claim eligibility and rollback.** Debugger and PostgreSQL checks showed `RUNNING`, budget 3, and one open attempt committed before HTTP for a queued job. A retry due one microsecond after the captured claim time was excluded. A retry due exactly at that time was claimed and kept its saved budget of 2. A rejected guarded update created no attempt. An invalid attempt-number insert rolled back the job update.
- **Retry and completion.** With a temporary loopback JShell receiver and the separate PostgreSQL database, HTTP 503 committed `RETRY_WAIT` with a due time and a finished attempt recording `RETRYABLE_FAILURE`, HTTP 503, and `HTTP_STATUS`. A later poll after the due time received 204. The job became `SUCCEEDED`, its due time was cleared, its saved budget stayed at 3, and it had exactly two finished attempts.
- **Completion rollback.** A temporary exception on a verification branch after both completion updates succeeded rolled back both writes. The job remained `RUNNING` with its saved budget and one open attempt with null result fields. The receiver saw one request. The developer removed the temporary faults used in the claim and completion checks. Source inspection confirmed their absence on `main`.
- **Retry across restart.** The developer confirmed observing 503 → 503 → 204 across a restart, with both expected retry due times and three saved attempts ending in `SUCCEEDED`.
- **Attempt exhaustion.** The developer confirmed that persistent retryable failure stopped at the saved attempt cap and the job ended in `FAILED`.

### Developer ownership

The isolated rollback checks provide evidence for the deliberate-fault part of the ownership exercise. During M4, the developer will complete the focused code change and its end-to-end run, explain the flow and transaction boundaries, identify three failure cases, and explain test coverage. See the [developer ownership exercise](docs/ROADMAP.md#developer-ownership-exercise-during-m4).

### Operational limits and handoff

A crash after claim or a failed completion can leave the job stuck in `RUNNING` with an open attempt. After restart, polling considers committed waiting jobs and skips `RUNNING`. A receiver may observe duplicate delivery if it already processed a request that the worker classified as retryable. Lease recovery and idempotency remain future work.

M4 will build on verified single-worker eligibility, claim and completion transactions, and retry behavior across restart. Claim behavior across independent workers still needs PostgreSQL verification. Developer Git review remains pending.
