# 0002 Execution timing and attempt history

**Status** Accepted and implemented.

**Context** Retries require both a current job state and a record of each execution attempt. Job-level timestamps alone cannot explain multiple deliveries, outcomes, or waits between attempts.

**Options** Add execution timestamps only to `jobs`, store current state in `jobs` with per-execution rows in `job_attempts`, record every state transition in a general audit table, or split queued and running jobs into separate tables.

**Decision** Keep one `jobs` row for current state and store each execution in `job_attempts` (see [Flyway V3](../../src/main/resources/db/migration/V3__add_retry_scheduling_and_attempts.sql)). `jobs.next_attempt_at` is non-null exactly when `status` is `RETRY_WAIT`. First claim freezes `durable-jobs.retry.max-attempts` in `jobs.max_attempts`; later claims preserve it. Attempt numbers start at 1 with a unique `(job_id, attempt_number)` constraint. `RetryPolicy` schedules capped exponential backoff from `finished_at` using `initial-delay` and `max-delay`, persisting the due time so restarts do not recalculate an already scheduled retry. Execution timestamps use the UTC `Clock` truncated to microseconds with no wall-clock order constraint. Attempt completion updates the attempt row and next job state in one transaction; HTTP stays outside under [ADR 0003](0003-execution-transaction-boundaries.md).

**Consequences** The database enforces valid row shapes and unique attempt numbers while avoiding redundant audit/queue tables. Reason codes record safe failure classifications without payloads, response bodies, or exception text. An open attempt does not prove whether HTTP ran; stranded `RUNNING` rows are handled by [ADR 0006](0006-bounded-worker-crash-recovery.md).

**Verification** Verification evidence is recorded in [VERIFICATION.md](../VERIFICATION.md#submission-execution-and-retries).
