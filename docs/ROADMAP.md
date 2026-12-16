# Development roadmap

Foundation review and explicit developer approval precede M1. Work one approved milestone and manageable task at a time. Runtime evidence and unrecorded checks live in [CURRENT.md](../CURRENT.md); repository documentation is consolidated at milestone closeout under [AGENTS.md](../AGENTS.md).

| Milestone | Deliverable | Acceptance evidence |
|---|---|---|
| 1. Durable submission | Approved API/schema, Flyway migration, JPA submission and lookup. | Submit, restart, retrieve the same queued UUID, inspect the row; invalid input creates no job, unknown IDs return 404, failed commit yields no 202. |
| 2. Execute one webhook | One scheduled worker claims and commits, delivers to a fixed local receiver with timeouts, then records a terminal outcome. | Committed claim visible while delivery is delayed, HTTP outside a transaction, receiver evidence and stored final outcome. |
| 3. Retries and history | Classify retryable outcomes, record attempt history, schedule backoff, cap total attempts, and persist attempt outcome with next job state. | Receiver returns 503 twice then 204: three attempts, appropriate due times, and success; persistent failure stops at the cap. |
| 4. Concurrent workers | Choose and verify an atomic claim strategy against PostgreSQL and bound claimed work to execution capacity. | Two independent workers race for one eligible job: one successful claim and one receiver call, with the database mechanism explained. |

M1 is accepted based on developer reports. M2 implementation is closed out with developer-reported working behavior; this does not supply missing detailed acceptance, automated-test, or learning evidence. See the [closeout](../CURRENT.md) for those distinctions. The [M2 ADR](decisions/0003-m2-execution-transaction-boundaries.md) records the shipped transaction design.

The next work is M3 design: retryable outcomes, attempt history, backoff, and the total attempt cap. The [timing/history proposal](decisions/0002-m3-execution-timing-and-history.md) remains Proposed; this handoff authorizes no M3 code or schema.

After v1, consider leases with stale-worker protection, submission/receiver idempotency, then queue and worker metrics as separate extensions.
