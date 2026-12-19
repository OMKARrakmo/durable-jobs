# 0002 M3 execution timing and history

**Status:** Accepted for M3 retry scheduling and attempt persistence. Execution integration is implemented.

## Context

Retries require both a current job state and a record of each execution attempt. Job-level timestamps alone cannot explain multiple deliveries, their outcomes, or the wait between attempts.

## Options

- Add execution timestamps to `jobs` only. This retains only one execution's timing.
- Keep current state in `jobs` and record each execution in `job_attempts`.
- Record every state transition. This supports a broader audit trail but still needs attempt data to explain delivery results.
- Separate queued and running jobs into different tables. This adds transactional row movement without providing attempt history.

## Decision

Keep one `jobs` row as the source of current state and store execution history in `job_attempts`.

### Current state and retry scheduling

`jobs.status` represents queue membership, including `RETRY_WAIT`. A job has a `next_attempt_at` exactly when it is in `RETRY_WAIT`.

New jobs are `QUEUED` with no due time or attempt budget. On first claim, execution freezes the configured total attempt budget in `jobs.max_attempts`. Later claims preserve it. Attempt numbers start at one and come from the saved attempt rows.

For a retryable failure with budget remaining, `RetryPolicy` adds a delay to `finished_at`. The first retry uses `durable-jobs.retry.initial-delay`. Each subsequent retry doubles the delay up to `durable-jobs.retry.max-delay`. Completion saves the resulting due time, so restarting the worker does not recalculate an already scheduled retry. Later retry decisions use the delay settings active when those decisions are made.

### Attempt history

Each attempt belongs to a job and has a unique `(job_id, attempt_number)` pair. It records claim time, finish time, outcome, and optional HTTP status and safe reason code.

An open attempt has a claim time and no result fields. A finished attempt requires a finish time and an outcome of `SUCCEEDED`, `RETRYABLE_FAILURE`, or `PERMANENT_FAILURE`. HTTP status is optional because delivery can fail before a response arrives. Reason codes classify failures without storing payloads, response bodies, or exception text.

The complete schema and constraints are defined in [Flyway V3](../../src/main/resources/db/migration/V3__add_retry_scheduling_and_attempts.sql).

### Timing and completion

`claimed_at` is sampled during claim to represent entry into `RUNNING`. `finished_at` records when the worker observes the delivery result. Execution uses the UTC `Clock` with timestamps truncated to microseconds. Neither timestamp represents an exact database commit time. No timestamp-order constraint is imposed because wall-clock time can move backwards.

Completion persists the attempt result and next job state in one transaction. External HTTP remains outside database transactions under [ADR 0003](0003-m2-execution-transaction-boundaries.md).

## Rationale

Attempt history records observed execution timing and outcomes, while the job row supports current-state queries and scheduling. A general transition audit and separate queue tables add machinery that M3 does not require. Job-level execution timestamps would duplicate attempt data without an established query need.

## Consequences

The database enforces valid row shapes and unique attempt numbers; execution code must assign consecutive numbers and coordinate attempt completion with job state changes. An unfinished attempt does not prove whether HTTP ran. A crash can leave the job `RUNNING` with an open attempt; recovery remains separate work.

## Implementation and verification

V3, entity mappings, and execution integration are implemented. Verification evidence and operational limits are recorded only in [CURRENT.md](../../CURRENT.md).
