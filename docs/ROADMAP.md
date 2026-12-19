# Development roadmap

Foundation review and explicit developer approval precede M1. Work one approved milestone and manageable task at a time. Verified outcomes are recorded in [CURRENT.md](../CURRENT.md); repository documentation is consolidated at milestone closeout under [AGENTS.md](../AGENTS.md).

| Milestone | Deliverable | Acceptance evidence |
|---|---|---|
| 1. Durable submission | Approved API/schema, Flyway migration, JPA submission and lookup. | Submit, restart, retrieve the same queued UUID, inspect the row; invalid input creates no job, unknown IDs return 404, failed commit yields no 202. |
| 2. Execute one webhook | One scheduled worker claims and commits, delivers to a fixed local receiver with timeouts, then records a terminal outcome. | Committed claim visible while delivery is delayed, HTTP outside a transaction, receiver evidence and stored final outcome. |
| 3. Retries and history | Classify retryable outcomes, record attempt history, schedule backoff, cap total attempts, and persist attempt outcome with next job state. | Receiver returns 503 twice then 204: three attempts, appropriate due times, and success; persistent failure stops at the cap. |
| 4. Concurrent workers | Choose and verify an atomic claim strategy against PostgreSQL and bound claimed work to execution capacity. | Two independent workers race for one eligible job: one successful claim and one receiver call, with the database mechanism explained. |

M1 is accepted based on developer reports. M2 implementation is complete. The [M2 ADR](decisions/0003-m2-execution-transaction-boundaries.md) records the shipped transaction design.

### After M3: developer ownership exercise

The purpose of M1–M3 is for the developer to understand and own the code, not only to get it working. After M3 is verified, the developer will complete this exercise in a separate branch:

1. Make one small, focused code change.
2. Run the complete flow end to end — submission, persisted job, worker claim, webhook delivery, retry/history, and final outcome.
3. Intentionally introduce a failure scenario in that branch only.
4. Diagnose the failure, handle it, and re-run the flow until the expected behaviour is restored.

By completion, the developer should be able to explain the job flow, the key classes, and why each transaction boundary exists. The intentional fault stays in the exercise branch and is not merged into the main branch.

M3 Task 3 (retry policy and configuration) is complete. The [timing/history ADR](decisions/0002-m3-execution-timing-and-history.md) is accepted. M3 Task 4 implementation and its requested manual checks are complete: first-claim budget freezing, attempt insertion, retry scheduling, and transactional attempt/job completion. Verification evidence is recorded in [CURRENT.md](../CURRENT.md). Developer Git review, M3 end-to-end acceptance, and the developer ownership exercise remain pending.

After v1, consider leases with stale-worker protection, submission/receiver idempotency, then queue and worker metrics as separate extensions.
