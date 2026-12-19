# Development roadmap

Foundation review and explicit developer approval precede M1. Work one approved milestone and manageable task at a time. Verified outcomes are recorded in [CURRENT.md](../CURRENT.md); repository documentation is consolidated at milestone closeout under [AGENTS.md](../AGENTS.md).

| Milestone | Deliverable | Acceptance evidence |
|---|---|---|
| 1. Durable submission | Approved API/schema, Flyway migration, JPA submission and lookup. | Submit, restart, retrieve the same queued UUID, inspect the row; invalid input creates no job, unknown IDs return 404, failed commit yields no 202. |
| 2. Execute one webhook | One scheduled worker claims and commits, delivers to a fixed local receiver with timeouts, then records a terminal outcome. | Committed claim visible while delivery is delayed, HTTP outside a transaction, receiver evidence and stored final outcome. |
| 3. Retries and history | Classify retryable outcomes, record attempt history, schedule backoff, cap total attempts, and persist attempt outcome with next job state. | One worker receives 503 twice then 204 across a restart. The same job has both expected retry due times and three finished attempts ending in success. Persistent retryable failure ends in `FAILED` at the saved attempt cap. |
| 4. Concurrent workers | Choose and verify an atomic claim strategy against PostgreSQL and bound claimed work to execution capacity. | Two independent workers race for one eligible job: one successful claim and one receiver call, with the database mechanism explained. |

M1 is accepted based on developer reports. M2 implementation is complete. The [M2 ADR](decisions/0003-m2-execution-transaction-boundaries.md) records the shipped transaction design.

M3 is accepted for a single worker based on [developer verification](../CURRENT.md#developer-verification). The [M3 ADR](decisions/0002-m3-execution-timing-and-history.md) records the timing and history design. M4 remains a handoff item.

### Developer ownership exercise during M4

During M4, the developer completes the ownership exercise in a separate branch or worktree:

1. Make one small, focused code change.
2. Run the complete flow from submission through persistence, claim, webhook delivery, retry history, and the final outcome.
3. Intentionally introduce a failure scenario in that branch only.
4. Diagnose the failure, handle it, and re-run the flow until the expected behaviour is restored.

Before merge, the developer explains the job flow, key classes, transaction boundaries, and existing tests, and identifies three failure cases. Keep intentional faults opt-in and isolated from `main`. [CURRENT.md](../CURRENT.md#developer-ownership) tracks evidence for the exercise.

After v1, consider leases with stale-worker protection, submission/receiver idempotency, then queue and worker metrics as separate extensions.
