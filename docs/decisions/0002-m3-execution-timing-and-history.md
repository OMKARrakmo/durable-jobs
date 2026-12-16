# 0002 M3 execution timing and history

**Status** Accepted for M3 Task 1: retry scheduling and attempt persistence. Execution integration remains later M3 work.

**Context** The current jobs row stores submission time and current status, but cannot explain when execution started or finished. M3 already requires retry attempt history. The developer proposed whether from/to/timestamp history is sufficient.

**Options** Keep one jobs table with current status and optional execution timestamps; add per-attempt timing and outcomes for M3; add a general state-transition history with from_status, to_status, and changed_at; or move jobs between separate queued/running tables. Developer suggested that a single jobs table with attempt history is sufficient for M3, and that a general transition history or separate queued/running tables would be overengineering.

**Decision** Retain one jobs row as the current state source and use per-attempt history for execution timing and outcomes. Flyway V3 extends V2; V1 and V2 remain unchanged. The development database has no existing jobs, so no backfill or legacy compatibility path is needed.

`jobs.status` gains `RETRY_WAIT`. Nullable `next_attempt_at` is populated exactly when the status is `RETRY_WAIT`; nullable `max_attempts` must be at least 1 when populated. New submissions remain `QUEUED` with both fields null. Task 4 will freeze the configured total attempt budget on first claim. Attempt numbering will be derived from attempt rows during execution integration, without a second counter on `jobs`.

`job_attempts` stores a generated UUID, a required `job_id` foreign key, positive `attempt_number`, required `claimed_at`, nullable `finished_at`, nullable `outcome`, optional `http_status`, and optional `reason_code`. The pair `(job_id, attempt_number)` is unique. `JobAttempt` references its job lazily; `Job` has no collection of attempts. UUID generation and `Instant`/`timestamptz` mappings follow `Job` conventions.

An open attempt has no finish time, outcome, HTTP status, or reason code. A finished attempt requires a finish time and one of `SUCCEEDED`, `RETRYABLE_FAILURE`, or `PERMANENT_FAILURE`; this vocabulary is available for Task 2 classification. HTTP status, when present, is limited to 100–599 and is optional because transport failures can precede a response. A reason code starts with an uppercase ASCII letter and contains at most 64 uppercase ASCII letters, digits, or underscores. It is a safe classification token, not free-form diagnostic text. Payloads, receiver bodies, exception messages, and stack traces do not belong in this table.

These constraints enforce row identity, ownership, numbering, due-time consistency, and open/finished result shape. They do not require consecutive attempt numbers, tie HTTP status to an outcome, or define retry classification before Task 2. No timestamp-order constraint is added: wall-clock samples can move backwards.

During execution integration, `claimed_at` will be sampled during claim, representing entry into `RUNNING`, not the start of HTTP or the exact commit time. `finished_at` will represent when the worker observed the result, not when completion committed. Completion will persist the attempt result and next job state together in one transaction; external HTTP remains outside transactions as in [ADR 0003](0003-m2-execution-transaction-boundaries.md). Do not add job-level timing columns that duplicate attempt data without a concrete query requirement.

A general transition history answers when state changed but does not by itself explain each HTTP attempt or failure. Add it only if auditing every transition becomes an approved requirement. Separate queued/running tables add row movement and transactional coordination without solving a current need; this would be overengineering for the current milestones.

**Consequences** Queue membership remains represented by `jobs.status`. Attempt history will explain retries and observed execution durations once integrated. An unfinished attempt cannot establish whether HTTP ran; crash recovery remains a separate extension. Task 1 adds persistence only: the M2 worker still writes no attempt rows and retains its existing claim, HTTP, and terminal-completion behavior. Retry calculations, classification, budget freezing, and atomic attempt/job completion are not implemented by this task.

**Verification** The developer reported that the Task 1 checks passed: applying V3 through application startup, Hibernate entity mapping validation, and PostgreSQL schema inspection. Retry calculations, HTTP classification, and completion atomicity will be tested in the slices that implement them.
