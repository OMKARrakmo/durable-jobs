# Development roadmap

Foundation review and explicit developer approval precede M1. Work one approved milestone and manageable task at a time. Verified outcomes are recorded in [CURRENT.md](../CURRENT.md); repository documentation is consolidated at milestone closeout under [AGENTS.md](../AGENTS.md).

| Milestone | Deliverable | Acceptance evidence |
|---|---|---|
| 1. Durable submission | Approved API/schema, Flyway migration, JPA submission and lookup. | Submit, restart, retrieve the same queued UUID, inspect the row; invalid input creates no job, unknown IDs return 404, failed commit yields no 202. |
| 2. Execute one webhook | One scheduled worker claims and commits, delivers to a fixed local receiver with timeouts, then records a terminal outcome. | Committed claim visible while delivery is delayed, HTTP outside a transaction, receiver evidence and stored final outcome. |
| 3. Retries and history | Classify retryable outcomes, record attempt history, schedule backoff, cap total attempts, and persist attempt outcome with next job state. | One worker receives 503 twice then 204 across a restart. The same job has both expected retry due times and three finished attempts ending in success. Persistent retryable failure ends in `FAILED` at the saved attempt cap. |
| 4. Concurrent workers | Choose and verify an atomic claim strategy against PostgreSQL, bound claimed work to execution capacity, and measure throughput and fairness. | Two independent workers race for one eligible job: one successful claim and one receiver call, with the database mechanism explained. Record throughput and fairness measurements under an agreed workload and criteria. |

M1 is accepted based on developer reports. M2 implementation is complete. The [M2 ADR](decisions/0003-m2-execution-transaction-boundaries.md) records the shipped transaction design.

M3 is accepted for a single worker based on [developer verification](../CURRENT.md#developer-verification). The [M3 ADR](decisions/0002-m3-execution-timing-and-history.md) records the timing and history design. M4 is in progress.

### M4 progress

- **Task 1 complete:** demonstrate the existing claim race with two independent JVMs and explicit PostgreSQL blocker evidence. The developer-reported results are recorded in [CURRENT.md](../CURRENT.md#developer-verification-task-1).
- **Task 2 implemented and focused check verified; developer diff review pending:** use the selected PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` query so B can commit J2 while A holds J1's claim lock. See [developer verification](../CURRENT.md#developer-verification-task-2) and [ADR 0004](decisions/0004-m4-skip-locked-claiming.md).
- **Task 3 pending:** run the full one-job repeat, check capacity during HTTP, and verify due-retry timing boundaries and attempt numbering through the native selection. Reuse M3's recorded rollback evidence unless a changed behavior requires another check.
- **Throughput and fairness measurement pending and required:** choose a method and record the results as described below.

The [current limitations](../CURRENT.md#limitations-and-why) own the remaining operational boundaries and must be revised as implementation or evidence changes. Later M4 task handoffs must include "Limitations and why". Crash recovery and receiver idempotency remain separate design decisions without a milestone assignment here.

### Required throughput and fairness measurement

**This is crucial: the controlled debugger experiment does not measure throughput or fairness. M4 requires explicit measurement; the contention demonstration alone is insufficient.**

Before running a measurement, agree on a bounded method, representative workload, and criteria for interpreting the results. Record worker count, polling settings, job count and arrival pattern, receiver behavior, run duration, and any instrumentation that affects execution.

Measure completed jobs per second for throughput. For fairness, examine work distribution across workers and how long eligible jobs wait, including the oldest waiting jobs so that aggregate throughput cannot hide starvation. Equal per-worker counts alone do not establish job fairness. The exact method and criteria remain pending; no performance or fairness claim is currently verified.

Record observed results and their limitations once in CURRENT.md. Keep this requirement separate from the functional contention evidence and the developer ownership exercise. Future production metrics remain separate from this bounded M4 measurement.

### Developer ownership exercise during M4

During M4, the developer completes the ownership exercise in a separate branch or worktree:

1. Make one small, focused code change.
2. Run the complete flow from submission through persistence, claim, webhook delivery, retry history, and the final outcome.
3. Intentionally introduce a failure scenario in that branch only.
4. Diagnose the failure, handle it, and re-run the flow until the expected behaviour is restored.

Before merge, the developer explains the job flow, key classes, transaction boundaries, and existing tests, and identifies three failure cases. Keep intentional faults opt-in and isolated from `main`. [CURRENT.md](../CURRENT.md#developer-ownership) tracks evidence for the exercise.

After v1, consider leases with stale-worker protection, submission/receiver idempotency, then queue and worker metrics as separate extensions.
