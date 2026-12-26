# ADR 0006: Bounded worker crash recovery

Status: Accepted by the developer for Task 3. Implementation and verification status: [CURRENT.md](../../CURRENT.md#worker-crash-recovery-task-3).

## Context

A crash after claim commit leaves a job RUNNING with an open attempt. The receiver may already have committed its effect. Recovery must release stranded work without allowing an old attempt to overwrite a newer owner, and must continue while delivery waits for HTTP.

## Decision

Each enabled process runs two synchronous fixed-delay schedules on Boot's `ThreadPoolTaskScheduler` with two platform threads. Delivery retains its poll delay. Recovery defaults to 30s between invocations and at most 10 jobs per invocation, both configurable with positive values. No custom scheduler, async handoff, inline timer, or drain loop is needed.

In one transaction, capture PostgreSQL time and select expired RUNNING jobs with `lease_expires_at <= cutoff`, ordered by lease expiry and UUID, using `LIMIT` and `FOR UPDATE SKIP LOCKED`. Reuse V4's partial index. Lock the whole selected job batch before reading attempts. Reload each job after earlier bulk updates clear JPA's context; database locks remain held.

Close the exact owning open attempt as ABANDONED, with null HTTP status and LEASE_EXPIRED reason. Use persisted attempt number and saved job budget. An abandoned execution consumes budget. With budget remaining, schedule capped exponential backoff from the PostgreSQL recovery timestamp; otherwise mark FAILED. Clear both ownership fields with the next job state in one update. All writes commit together; inconsistencies or unexpected counts roll back the entire batch. The scheduled boundary catches and logs safe exception types only after the transaction unwinds.

Expiry permits recovery but does not revoke ownership by itself. Completion and recovery take the job lock before attempt writes. Completion that wins can succeed after expiry. Recovery that wins clears ownership, making the old completion STALE. A later ordinary claim creates a fresh attempt with the same job UUID.

## Alternatives and consequences

Inline recovery would stop during a slow delivery. A Redis deadline queue or additional scheduler introduces coordination unnecessary for this PostgreSQL-backed milestone. Draining all expired rows in one invocation would remove the bounded transaction and scheduler workload.

One corrupt selected job rolls back its whole batch. SKIP LOCKED avoids conflicting row-lock waits, but not every database wait. Sweep intervals are delays after completion, not deadlines. Multiple processes may divide a backlog without guaranteeing fairness. A final abandoned execution may be FAILED despite a committed receiver effect; this task does not reconcile receiver state. Reference-receiver receipts still protect its transactional effect while retained.
