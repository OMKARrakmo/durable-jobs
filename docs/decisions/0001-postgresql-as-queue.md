# 0001 Use PostgreSQL as the job queue

**Status** Accepted for the v1 architecture.

**Context** A solo developer needs to demonstrate durable submission, retry history, and concurrent claiming for one webhook job type.

**Options** Keep queue and job state in PostgreSQL, or introduce a broker alongside the database.

**Decision** Use the job record in PostgreSQL as the queue and state source. Use Spring Data JPA for persistence and Flyway for schema evolution.

**Consequences** Submission has one commit boundary. Polling, scheduling, claim contention, attempt history, and lease-based crash recovery are all PostgreSQL concerns.

**Verification** Milestone evidence and its limits are recorded in [CURRENT.md](../../CURRENT.md), covering durable submission (M1), execution and retries (M2–M3), concurrent `SKIP LOCKED` claiming (M4), and bounded worker crash recovery. This storage decision alone establishes no concurrency or recovery guarantee; see the follow-on decisions below.

**Related decisions**

- [0002 M3 execution timing and history](0002-m3-execution-timing-and-history.md) — retry scheduling, saved attempt budget, and per-attempt persistence.
- [0003 M2 execution transaction boundaries](0003-m2-execution-transaction-boundaries.md) — claim commit before HTTP, separate ownership-checked completion transaction.
- [0004 M4 PostgreSQL SKIP LOCKED claiming](0004-m4-skip-locked-claiming.md) — non-blocking row-lock selection across concurrent workers.
- [0005 Receiver idempotency by job UUID](0005-receiver-idempotency.md) — `Idempotency-Key` contract and unique-key deduplication in the reference receiver.
- [0006 Bounded worker crash recovery](0006-bounded-worker-crash-recovery.md) — independent fixed-delay sweep recovering expired `RUNNING` leases with `SKIP LOCKED`.
