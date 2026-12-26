# 0006 Bounded worker crash recovery

**Status** Accepted and implemented.

**Context** A crash after claim commit leaves a job `RUNNING` with an open attempt while the receiver may already have committed its effect. Recovery must reclaim stranded work without letting stale attempts overwrite newer owners, and must run even while delivery waits on HTTP.

**Options** Inline recovery inside the delivery loop (stalls during slow HTTP), add a Redis deadline queue or custom scheduler (extra infrastructure), drain all expired rows in one transaction (unbounded workload), or run a separate fixed-delay bounded sweep on Spring Boot's two-thread `ThreadPoolTaskScheduler`.

**Decision** Run delivery and recovery as separate fixed-delay loops on Spring Boot's `ThreadPoolTaskScheduler` (two platform threads). Each recovery transaction selects a bounded batch of expired `RUNNING` jobs using PostgreSQL time and `FOR UPDATE SKIP LOCKED`, closes each open attempt as `ABANDONED` (null HTTP status, reason `LEASE_EXPIRED`), and atomically clears ownership while scheduling capped backoff retry (if saved budget remains) or marking `FAILED`. Any inconsistency rolls back the batch. Expiry permits recovery without revoking ownership; the job row lock decides whether completion or recovery wins, making a late completion return `STALE`. See [recovery architecture](../ARCHITECTURE.md#recovery-transaction) for defaults, indexing, and JPA reload mechanics.

**Consequences** One corrupt selected job rolls back its batch. `SKIP LOCKED` avoids row-lock waits but not every database wait. Sweep intervals are fixed delays after completion, not deadlines, and multi-process backlog splitting has no fairness guarantee. Final-budget abandonment can mark a job `FAILED` even if the receiver committed its effect; receiver state is not reconciled.

**Verification** Policy tests, integration rollback checks, and runtime crash-recovery scenarios are recorded in [VERIFICATION.md](../VERIFICATION.md#worker-crash-recovery).
