# Current project status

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

The focused source modification with an end-to-end submission/retry run and understanding of the existing automated tests remain pending. Changing `now` in the debugger counts toward boundary verification, not the source-modification requirement. These ownership gaps block marking the feature ready to merge; they do not invalidate the functional observations above. See the [ownership criteria](docs/ROADMAP.md#developer-ownership-exercise-during-m4).

### Limitations and why

- A crash, unexpected delivery exception, or failed completion can strand a job in `RUNNING` with an open attempt because selection excludes that state. Restart alone does not recover it.
- Exclusive claiming of an attempt does not ensure exactly-once receiver effects. A receiver can act before a response is lost or times out; a later retry can repeat the effect.
- The controlled debugger checks do not measure throughput or fairness. Available-row ordering does not guarantee global FIFO; table-level locks can still cause waits. See [architecture](docs/ARCHITECTURE.md#claim-transaction).
- Recovery, receiver idempotency, and measurement remain [future work](docs/ROADMAP.md#later-milestones), outside M4 functional acceptance.

### Next decision

Review this closeout and the local Git diff. Commits remain the developer's decision; the ownership gaps above remain pending.

Should the engine recover a job left RUNNING with an open attempt after a worker crashes, given that the receiver may already have acted?

Future milestone numbering, ordering, and implementation remain open.
