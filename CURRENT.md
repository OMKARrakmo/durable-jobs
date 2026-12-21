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

M4 builds on this single-worker evidence. Current limitations and the next decision are recorded below.

## M4: concurrent workers

Task 1's baseline contention experiment is verified by developer-performed IntelliJ debugging, PostgreSQL queries, and a temporary loopback JShell receiver. The inspected source matched commit `d86ffc3fcdee753a3312fe3cf8ff711faba3c40b`. M4 is still in progress; this baseline does not select the claim strategy.

### Developer verification: Task 1

The developer used the separate local database `durable_jobs_claim_check` and two independent JVMs. One fresh job, `aea402bf-09a1-415e-a08c-4284d529546f`, was submitted with marker `m4-race-01` while polling was disabled. Before worker startup, the database contained one `QUEUED` job and no attempts for it.

| Observation | Developer-reported result |
|---|---|
| Claim connections | A: PID `12408`, application name `m4-worker-a`; B: PID `11356`, application name `m4-worker-b`. Both transaction-bound EntityManagers reported the experiment database and `read committed`. |
| Candidate selection | Both JVMs selected the submitted UUID before either guarded update executed. |
| Actual contention | While A was paused after its update and before commit, B was `active`, waiting on `Lock` / `transactionid`; `pg_blocking_pids(11356)` returned `{12408}`. |
| Claim results | A updated one row. After A committed, B updated zero rows, received an empty claim, and returned before delivery. |
| Commit before HTTP | With A paused before delivery, a separate database session saw `RUNNING`, null `next_attempt_at`, saved budget 3, and exactly one open attempt numbered 1. Receiver count was zero. |
| Completion | After A resumed, the job was `SUCCEEDED` with null due time and budget 3. Exactly one finished attempt numbered 1 recorded `SUCCEEDED` and HTTP 204. Receiver count for the marker was one. |

The experiment establishes this controlled interleaving. It reuses M3's recorded claim and completion rollback evidence above; those fault checks were not repeated in Task 1.

### Limitations and why

Keep this section current as M4 work changes behavior or supplies evidence. Each later M4 task handoff must include a short "Limitations and why" section describing the remaining boundaries.

- **Unused worker capacity after a lost claim.** `claimNext()` selects one candidate and returns empty if its guarded update loses. Another eligible job, J2, can remain waiting even when B has capacity. Task 2 must use this baseline to decide whether `SKIP LOCKED` justifies a PostgreSQL-specific query; the strategy decision remains open.
- **Two-job capacity and due-retry numbering are unverified across workers.** One fresh job cannot establish either behavior. Task 3 will exercise those cases, using the existing M3 rollback evidence rather than repeating it without a new reason.
- **Duplicate external effects remain possible.** One receiver POST establishes the count for this successful attempt. A receiver can still act before the worker observes a timeout, and a later retry can repeat the effect. Receiver idempotency requires a separate design.
- **A crash or failed completion can strand work.** After claim commits, a job can remain `RUNNING` with an open attempt; polling skips it even after restart. Recovery must decide whether to redeliver when the receiver may already have acted. Carry this decision forward without assigning it a milestone number.
- **Crucial: throughput and fairness have not been measured.** Debugger coordination demonstrates contention correctness, but provides no evidence of processing rate, work distribution, or starvation under load. A deliberate measurement method is required during M4. Selecting the method, workload, and interpretation criteria, then recording measurements, remains open; see the [M4 measurement requirement](docs/ROADMAP.md#required-throughput-and-fairness-measurement).

### Next decision

Review the Task 1 baseline, then choose the claim strategy in Task 2. Throughput and fairness measurement remains required work alongside the remaining functional checks and developer ownership exercise. Developer Git review remains pending.
