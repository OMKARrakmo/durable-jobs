# Current project status

## Worker crash recovery: Tasks 1 and 2

The fixed PostgreSQL lease and attempt ownership fields are implemented. The developer reported completing the Task 1 manual verification after compiling and checking the claim checkpoint, completion, schema, and invalid lease configuration. These outcomes are developer reported; the agent did not run Maven or PostgreSQL for this task.

Task 2 ownership-checked completion is functionally verified based on the developer's report for checks A–D and Codex's PostgreSQL check for E. A guarded job update checks the current attempt UUID and clears ownership as the job leaves `RUNNING`; zero updated rows returns `STALE` before any attempt write. Expiry alone does not reject completion while the attempt still owns the job. See [architecture](docs/ARCHITECTURE.md#completion-transaction). Expired-attempt recovery is implemented and verified under Task 3 below.

The developer reported that Task 2 checks A–D passed: healthy 204 completion, completion after lease expiry while ownership remained current, stale completion with a mismatched attempt UUID, and stale repeated completion. Detailed SQL and debugger observations were not shared. Codex verified Task 2's atomic rollback case on December 25, 2026, in the developer-selected `durable_jobs` database. A temporary trigger scoped to one fresh job raised on finishing its attempt after the guarded job update. The worker logged `completion=persistence_failed`; a separate SQL read showed that job still `RUNNING` with the claimed attempt UUID and a non-null lease, and its attempt open. The trigger and function were removed.

In the task review, the developer explained that V4's immediate constraint requires the RUNNING ownership fields and that an attempt inserted before a failed guarded job update rolls back with the claim transaction.

## Worker crash recovery: Task 3

Implemented and functionally verified. `JobRecoverySweeper` independently calls transactional `JobRecoveryService.recoverBatch`; each invocation selects at most the configured batch size using PostgreSQL time, inclusive expiry, and `FOR UPDATE SKIP LOCKED`. The shipped recovery delay is 30s and batch size is 10. V5 adds `ABANDONED` without editing applied migrations. The developer implemented `RetryPolicy.decideAbandonment`, preserving the saved execution budget and shared capped backoff. See [architecture](docs/ARCHITECTURE.md#recovery-transaction) and [ADR 0006](docs/decisions/0006-bounded-worker-crash-recovery.md).

### Compilation and automated verification

The agent reviewed the implementation and the developer's four recovery integration tests. IntelliJ compilation passed with no reported problems on December 25, 2026. An offline Maven attempt could not resolve the cached Spring Boot parent; it is not recorded as a successful Maven build.

The agent executed 13 policy cases and four PostgreSQL recovery integration cases through JUnit: **17 passed, zero failures, zero skips**. To use only the developer-selected databases, a temporary copy of the integration test changed the connection and database/schema guards to a freshly created schema in `durable_jobs`; Flyway migrated that schema through V5. Behavior assertions were unchanged. The schema was removed afterward. The checked-in tests retain their separate `durable_jobs_test` default and require explicit test credentials. Recovery cases cover abandonment and backoff, exhausted budget, oldest-first bounded selection with untouched ineligible rows, and whole-batch rollback after an inconsistent owner. The earlier Maven report had skipped the four recovery tests; the subsequent JUnit run executed all four.

### Runtime verification

At the developer's request, the agent executed the runtime checks on December 25, 2026, using two actual sender JVMs on loopback ports 8080 and 8082, `durable_jobs`, and the existing reference receiver on 8081 with `durable_jobs_receiver`. Remaining scenarios used a temporary Java debugger harness outside the repository. It controlled individual threads, real scheduled invocations, HTTP, process termination, and separate JDBC observations. It used 2s delivery polling for coordination, retaining 30s leases, 30s recovery delay, batch size 10, and the two-thread scheduler. The budget-one sender temporarily used budget 1. Lease expiry was observed from PostgreSQL without changing the system clock. Pauses were outside application transactions except for the deliberate overlapping-lock check.

| Scenario | Observed outcome |
|---|---|
| Healthy completion followed by sweep | The developer initially reported this check complete. The agent also observed fresh queued job `3db6d120-b795-4b3c-894f-96a511da55eb` finish with one attempt; it remained SUCCEEDED after the subsequent recovery invocation. |
| Actual crash after receiver commit | For `de3759f8-6d4a-42b3-ac26-e8672e0c4a69`, separate SQL confirmed RUNNING/open T1 before expiry, a committed receipt, and receiver counter 13 -> 14. A was force-killed before completion. B abandoned T1 with null HTTP status and LEASE_EXPIRED, cleared ownership, preserved budget 3, and scheduled exactly five seconds from recovery time. A fresh T2 completed with HTTP 204; one receipt and counter 14 remained. |
| Recovery wins; stale A resumes during open T2 | For `26d49ff5-aa39-4aff-9f19-1d38e5a9b07f`, A's old completion returned STALE while B's T2 was open before HTTP. Full job/T1/T2 SQL snapshots were unchanged by stale completion. T2 then succeeded with one receipt and one receiver increment. |
| Independent recovery in the same JVM | In the same stale-completion scenario, A's delivery thread remained suspended outside a transaction while A's own scheduled recovery committed abandonment. B's delivery and recovery were held outside transactions, establishing that A's recovery did the work. |
| Completion wins after expiry | For `7e9d70f4-5541-4361-a01d-6b2cc747b57f`, completion succeeded after PostgreSQL lease expiry while ownership remained current. The following scheduled recovery returned zero and left its successful attempt intact. |
| Budget one; actual crash before HTTP | For `3ab7c917-1c19-4508-ac43-a527990324df`, A saved budget 1 on claim and was force-killed before HTTP. B's scheduled recovery produced ABANDONED and FAILED with null due time and ownership, no T2, no receiver receipt, and no counter change. |
| Overlapping recovery transactions | A's sweep locked expired fixture `e5da07bc-a9ff-4ac6-a007-bce501e4d8a3`; a separate NOWAIT probe confirmed the lock. B's actual overlapping scheduled sweep committed zero recoveries before A was released. A then committed exactly one abandonment and transition. |
| Bounded batch alongside ordinary delivery | With 11 new expired fixtures, one scheduled invocation recovered 10 and left one RUNNING. While recovery paused after commit, the same JVM completed the healthy queued job above. The next invocation recovered the remaining one. |

Existing rows were not reset or deleted. New runtime fixtures remain as terminal history; final SQL showed no QUEUED, RUNNING, or RETRY_WAIT jobs. The disposable test schema and debugger breakpoints were removed, temporary sender processes stopped, and both original IntelliJ sender configurations restored. The reference receiver remained running. No Git inspection, commit, or merge was performed.

### Developer understanding

The developer wrote the abandonment decision and recovery integration tests, and identified RETRY_WAIT for the saved-budget review example. During focused review, they identified guarded completion and current attempt ownership, confirmed that completion does not check expiry, and explained that the job lock coordinates completion while other recovery workers skip it. The review clarified that completion waits for the lock and then rechecks ownership. They initially expected an earlier job's changes to survive a later batch inconsistency; after clarification, they correctly identified the rolled-back state as RUNNING with an open attempt. They selected PostgreSQL integration testing for that rollback guarantee and confirmed that sender FAILED does not prove the receiver never applied its effect.

Source modification and focused recovery-review evidence are present. An independent end-to-end explanation naming the recovery coordinator, transactional service, and repositories remains pending; the guided boundary answers do not establish that broader explanation. Prior M3 isolated fault-debugging evidence remains reusable. Final source and active-document review found no remaining functional issue in Task 3; functional verification is complete, while merge readiness still depends on the remaining flow/class explanation and the developer's Git decision.

## M1: durable submission

Accepted. The developer verified durable submission and lookup across restart, validation rejection without insertion, and failed submission commit without a 202 response. See the [API contract](docs/API.md).

## M2: execute one webhook

Implemented. The developer verified HTTP 204 success and HTTP, connection, and timeout failures against a local receiver. Claim commits before delivery; completion uses a separate transaction. See [architecture](docs/ARCHITECTURE.md).

## M3: retries and attempt history

Accepted for one worker based on developer verification.

### Developer verification

- Claim committed `RUNNING`, budget 3, and one open attempt before HTTP. A retry due after captured claim time was excluded; equality was eligible and preserved its saved budget of 2. A rejected claim created no attempt.
- An invalid attempt insert rolled back the claim update. A deliberate completion fault rolled back both completion writes, leaving `RUNNING` and an open attempt. Temporary application faults were removed.
- HTTP 503 scheduled a retry with a finished attempt. The developer confirmed 503 -> 503 -> 204 across restart, three attempts ending in `SUCCEEDED`, and persistent retryable failure ending in `FAILED` at the saved cap.

M3's isolated fault-debugging evidence also counts toward [developer ownership](#developer-ownership).

## M4: concurrent workers

Functional acceptance is complete based on developer-performed PostgreSQL verification. The developer reviewed the Task 2 diff. Merge readiness remains pending the separate [ownership evidence](#developer-ownership). The selected strategy is recorded in [ADR 0004](docs/decisions/0004-m4-skip-locked-claiming.md).

### Developer verification: Task 1

Before Task 2 replaced the nonlocking selection, the developer used two independent JVMs at READ COMMITTED and captured PostgreSQL evidence that B blocked behind A on the same job. A updated one row; B updated zero and returned without delivery. One committed attempt and one receiver POST ended in `SUCCEEDED` with HTTP 204.

### Developer verification: Task 2

The developer reported compile success. In IntelliJ and the separate PostgreSQL database `durable_jobs_claim_check`, A held J1's selection lock while B committed J2 before HTTP. The observer saw J1 `QUEUED` with no attempts and J2 `RUNNING` with budget 3 and one open attempt numbered 1. A `FOR UPDATE NOWAIT` probe confirmed J1 remained locked. M3 rollback evidence is reused.

### Developer verification: Task 3

On December 21–22, 2026, the developer used two independent IntelliJ Debug processes on loopback ports 8080 and 8082, the separate database `durable_jobs_claim_check`, a loopback JShell receiver on port 8081, and SQL observations from a separate session. These controlled checks passed:

| Check | Developer-reported observation |
|---|---|
| One-job overlap | A held J1's selection lock while the observer still saw `QUEUED`, null budget, and no attempts. B selected nothing and returned without HTTP. With A paused before HTTP after claim commit, J1 was `RUNNING` with budget 3 and one open attempt; receiver count was zero. After resuming, exactly one POST and one finished HTTP 204 attempt ended in `SUCCEEDED` with no due time. |
| Capacity during HTTP | The concurrent receiver accepted `m4-cap1` and held its response. While A waited, B completed `m4-cap2`: its log, receiver response event, and database showed `SUCCEEDED` with one finished HTTP 204 attempt while J1 still had one open attempt. Only then did the developer release J1. Both jobs finished successfully, with budget 3, no due time, one POST and one finished 204 attempt each. |
| Native retry selection | A real 503 created finished attempt 1, `RETRY_WAIT`, budget 3, and a due time five seconds after completion. With captured claim time one microsecond before that due time, B selected nothing and the database still had only attempt 1. At exact equality, B committed open attempt 2 and kept budget 3 despite its configured budget of 9; HTTP had not started. One subsequent POST returned 204. Final SQL showed `SUCCEEDED`, no due time, budget 3, and exactly two finished attempts: 503 then 204. Attempt 2's claim time equaled the saved due time. |

Capacity verification used an explicit ten-minute receiver gate and a temporary `durable-jobs.webhook.exchange-timeout=15m` launch override. The retry check temporarily configured B with `durable-jobs.retry.max-attempts=9`. Local polling is currently `10s`; debugger stops and receiver events coordinated execution rather than elapsed-time guesses. Remove the temporary launch overrides after the experiment.

Retry boundary control changed only the invocation's local `now` in the debugger; it did not change the system clock. After an accidental uncontrolled poll recorded a connection-failure attempt, an experiment-only fixture reset removed that attempt and restored the genuine post-503 checkpoint before repeating the boundary checks. The original attempt 1 and due time were retained. This verifies inclusive native selection and saved attempt numbering/budget, not scheduler punctuality or elapsed HTTP duration. M3's rollback evidence was reused without introducing another deliberate fault.

### Unexpected delivery exception logging

`JobWorker` now catches unexpected delivery runtime exceptions and logs safe job/attempt identifiers, the execution stage, and exception type before ending the poll. It leaves the committed job `RUNNING` and its attempt open; it does not infer a receiver outcome or retry. See [architecture](docs/ARCHITECTURE.md#outbound-http).

### HTTP error responses

`GlobalExceptionHandler` uses explicit handlers for validation/read/type errors (400), missing jobs (404), and other exceptions (500). A narrow compatibility handler keeps the existing controller/service `ResponseStatusException(BAD_REQUEST)` input rejections at 400 without changing those classes. The advice no longer extends `ResponseEntityExceptionHandler`; unlisted MVC exceptions can reach 500, and the entire validation-exception hierarchy maps to 400. See the [API error contract](docs/API.md#errors). Developer compilation and manual Postman verification remain pending.

### Developer ownership

M3 supplies the isolated fault-debugging evidence. During guided M4 review, the developer identified the worker/service/repository flow, explained that claim commit precedes HTTP, and identified worker crashes, database failures, and repeated webhook effects as risks. Locking, retry eligibility, and the distinction between stranded work and later duplicate effects needed clarification; the complete flow/key-class explanation remains partial.

At M4 closeout, the focused source modification and understanding of the M4 automated tests were pending. The debugger change to `now` supplied retry-boundary verification. The subsequent source-modification evidence is recorded under [receiver ownership](#receiver-ownership). See the [M4 ownership criteria](docs/ROADMAP.md#developer-ownership-exercise-during-m4).

## Receiver idempotency

The developer reported completing the sender and reference receiver builds. Functional acceptance is based on Codex's manual HTTP and PostgreSQL checks on December 24, 2026. The implementation and its scope are recorded in [ADR 0005](docs/decisions/0005-receiver-idempotency.md).

### Manual verification

| Check | Codex-observed result |
|---|---|
| First delivery | The job UUID matched one receipt. One finished attempt returned HTTP 204, the counter rose from 2 to 3, and the job reached `SUCCEEDED`. |
| Exchange timeout and retry | With a 20s receiver delay, 6s exchange timeout, 5s initial retry delay, and 2s poll interval, SQL saw the receipt and counter at 1 while sender attempt 1 was still open and the job was `RUNNING`. The receiver logged `applied` and `already-present` for the same UUID. Attempt 1 finished as `RETRYABLE_FAILURE` with `EXCHANGE_TIMEOUT` and a null HTTP status. Attempt 2 finished with HTTP 204, one receipt, a counter increase from 0 to 1, and final `SUCCEEDED`. |
| Concurrent duplicates | With the delay off, the debugger suspended only the first request thread at `WebhookReceiptService` line 20, after the insert and before commit. `pg_blocking_pids` showed the second insert waiting on a `transactionid` lock held by the first transaction. After release, both returned 204, with one receipt and a counter increase from 0 to 1. |
| Separate submissions | Identical JSON produced two job UUIDs and two matching receipts. Both jobs reached `SUCCEEDED` and the counter rose from 3 to 5. |
| Invalid headers | Missing and malformed `Idempotency-Key` values each returned HTTP 400 with `Invalid request`. Receipt count and counter stayed at 5. |

The timeout and overlap checks used temporary PostgreSQL schemas. Receiver rollback was discussed during ownership review. Codex also packaged both applications with tests skipped.

### Receiver ownership

The developer traced the submission, claim, delivery, and completion flow, then identified the stable job UUID and the new attempt ID on retry. They explained that the competing insert waits and that a waiting request can apply the effect after the first transaction rolls back. Their `WebhookReceiptService.receiveOnce` implementation was exercised in the verified submission and retry flow and counts as the focused source modification. M3 supplies the prior isolated fault-debugging evidence.

The developer identified a stranded `RUNNING` job, a wrong HTTP method at the receiver, and an exchange timeout. The review clarified the observed outcomes, the post-commit visibility of the receipt, and the distinction between a sender request assertion and receiver deduplication. The developer identified when the receipt becomes visible if the delay moves inside the transaction and confirmed the webhook test's header assertion cannot establish the database effect. An independent explanation of the full `WebhookClientTests` coverage remains pending.

## Limitations and next decision

- A crash, unexpected delivery exception, or failed completion leaves a job `RUNNING` until an eligible sweep commits recovery. Without an enabled worker process, recovery does not run. Final-budget abandonment can mark the job `FAILED` even if the receiver already committed its effect.
- Repeat deliveries are possible after a timeout. The reference receiver limits its transactional PostgreSQL effect to one committed application per job UUID while the receipt is retained. Other receivers must implement their own handling of repeat deliveries. See [ADR 0005](docs/decisions/0005-receiver-idempotency.md).
- The controlled debugger checks do not measure throughput or fairness. Available-row ordering does not guarantee global FIFO; table-level locks can still cause waits. See [architecture](docs/ARCHITECTURE.md#claim-transaction).

Task 3 functional verification is complete. The next step is the developer understanding review and Git decision. Submission idempotency and throughput and fairness measurement remain [deferred](docs/ROADMAP.md#later-milestones).
