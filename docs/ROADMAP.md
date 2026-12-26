# Development roadmap

Foundation review and explicit developer approval precede M1. Work one approved milestone and manageable task at a time. Verified outcomes are recorded in [CURRENT.md](../CURRENT.md); repository documentation is consolidated at milestone closeout under [AGENTS.md](../AGENTS.md).

| Milestone | Deliverable | Acceptance evidence |
|---|---|---|
| 1. Durable submission | Approved API/schema, Flyway migration, JPA submission and lookup. | Submit, restart, retrieve the same queued UUID, inspect the row; invalid input creates no job, unknown IDs return 404, failed commit yields no 202. |
| 2. Execute one webhook | One scheduled worker claims and commits, delivers to a fixed local receiver with timeouts, then records a terminal outcome. | Committed claim visible while delivery is delayed, HTTP outside a transaction, receiver evidence and stored final outcome. |
| 3. Retries and history | Classify retryable outcomes, record attempt history, schedule backoff, cap total attempts, and persist attempt outcome with next job state. | One worker receives 503 twice then 204 across a restart. The same job has both expected retry due times and three finished attempts ending in success. Persistent retryable failure ends in `FAILED` at the saved attempt cap. |
| 4. Concurrent workers | Choose and verify an atomic claim strategy against PostgreSQL and bound claimed work to execution capacity. | Two independent workers race for one eligible job: one successful claim and one receiver call, with the database mechanism explained. |

M1 is accepted based on developer reports. M2 implementation is complete. The [M2 ADR](decisions/0003-m2-execution-transaction-boundaries.md) records the shipped transaction design.

M3 is accepted for a single worker based on [developer verification](../CURRENT.md#developer-verification). The [M3 ADR](decisions/0002-m3-execution-timing-and-history.md) records the timing and history design. M4 functional acceptance is complete; merge readiness remains pending [developer ownership evidence](../CURRENT.md#developer-ownership).

### M4 progress

- **Task 1 complete:** demonstrate the existing claim race with two independent JVMs and explicit PostgreSQL blocker evidence. The developer-reported results are recorded in [CURRENT.md](../CURRENT.md#developer-verification-task-1).
- **Task 2 complete and diff reviewed:** the selected PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` query lets B commit J2 while A holds J1's claim lock. See [developer verification](../CURRENT.md#developer-verification-task-2) and [ADR 0004](decisions/0004-m4-skip-locked-claiming.md).
- **Task 3 complete:** developer-performed one-job overlap, capacity during HTTP, and native retry-boundary checks passed. [CURRENT.md](../CURRENT.md#developer-verification-task-3) owns the observations and fixture details. M3's recorded rollback evidence is reused.
- **Task 4 functional closeout complete:** documentation reflects the reported results. Ownership review is partial and remains separate from functional acceptance; see [pending evidence](../CURRENT.md#developer-ownership). Git review and commits remain the developer's decision.

The [current limitations and next decision](../CURRENT.md#limitations-and-next-decision) track operational boundaries and the recovery handoff.

### Developer ownership exercise during M4

Before marking a feature ready to merge, retain evidence of the developer's explanation of the flow, key classes, transaction boundaries, existing tests, and three failure cases. Also retain a focused source modification and its complete run from submission through persistence, claim, HTTP, retry history, and final outcome, plus diagnosis and correction of an isolated deliberate fault.

M3 already supplies the fault-debugging evidence. Intentional faults remain opt-in and confined to a separate branch or worktree. [CURRENT.md](../CURRENT.md#developer-ownership) tracks the recorded and pending evidence separately from functional acceptance.

## Receiver idempotency

Implemented and functionally verified after M4. The sender uses a stable job UUID across attempts, and the local receiver commits a receipt and its PostgreSQL effect together. [ADR 0005](decisions/0005-receiver-idempotency.md) records the design. [CURRENT.md](../CURRENT.md#receiver-idempotency) records functional verification and ownership evidence.

## Worker crash recovery

Tasks 1 and 2 implement leases and ownership-checked completion. Task 3's approved independent scheduler, bounded recovery transaction, and developer-owned abandonment decision are implemented. Policy and integration cases passed, and all planned runtime scenarios are functionally verified. The developer understanding review remains separate and pending. [CURRENT.md](../CURRENT.md#worker-crash-recovery-task-3) owns status; [ADR 0006](decisions/0006-bounded-worker-crash-recovery.md) owns the decision.

## Later milestones

Lease fields and claim tokens are implemented. Ownership-checked completion is functionally verified based on the developer's A–D report and Codex's atomic rollback check; see [CURRENT.md](../CURRENT.md#worker-crash-recovery-tasks-1-and-2). Task 3 recovery implementation and verification status are recorded above. Recovery permits redelivery when the receiver may already have acted. Submission idempotency, throughput and fairness measurement, and production metrics remain future work.

### Throughput and fairness measurement

**This remains crucial future work: the controlled debugger experiments do not measure throughput or fairness. Measurement belongs to a later milestone and does not block M4 acceptance.**

When that milestone is planned, agree on a bounded method, representative workload, and criteria for interpreting the results. Record worker count, polling settings, job count and arrival pattern, receiver behavior, run duration, and any instrumentation that affects execution.

Measure completed jobs per second for throughput. For fairness, examine work distribution across workers and how long eligible jobs wait, including the oldest waiting jobs so that aggregate throughput cannot hide starvation. Equal per-worker counts alone do not establish job fairness. The exact method and criteria remain the developer's decision; no performance or fairness claim is currently verified.

Record observed results and their limitations once in CURRENT.md when this work is undertaken.
