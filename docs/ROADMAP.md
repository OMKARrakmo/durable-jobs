# Development roadmap

Foundation review and explicit developer approval precede M1. Each milestone builds on the preceding one. Record actual automated checks and developer observations in CURRENT.md.

| Milestone | Deliverable | Acceptance evidence |
|---|---|---|
| 1. Durable submission | Approve the API and schema, add the first Flyway migration, then implement submission and lookup with JPA. | Submit in Postman, restart, retrieve the same queued UUID, and inspect the row. Invalid input creates no job, unknown IDs return 404, and commit failure yields no 202. |
| 2. Execute one webhook | One worker claims one job and commits, calls a fixed local receiver with timeouts, then records success or terminal failure. | Observe the committed claim while the receiver is delayed. Verify HTTP runs outside a transaction. Check receiver evidence and the stored final outcome. |
| 3. Retries and history | Distinguish retryable failures, schedule exponential backoff, cap total attempts, and persist attempt outcome and next job state together. | Return 503 twice then 204. Verify three attempts, their due times, and success. Persistent failure stops at the cap. |
| 4. Concurrent workers | Choose an atomic claim strategy with real PostgreSQL and take only as much work as can execute. | Coordinate two independent workers racing for one eligible job. Verify one successful claim and one receiver call, and explain the database mechanism. |

After v1, consider expiring leases with stale-worker protection, submission and receiver idempotency, then queue and worker metrics. These are separate extensions.

## Current milestone status

As of 15 December 2026, M1 is implemented and all M1 functional acceptance checks are complete based on developer reports. The developer confirmed the final failed-commit check: generic 500, no 202/Location, and no persisted job. Latest automated test results remain unrecorded; developer-understanding evidence and merge readiness remain separate and incomplete. M2 Tasks 1-2 are authored; the developer reports Flyway V2 applied and preserved an existing QUEUED row, with Java claim/completion runtime verification pending Task 4. Task 3 is complete based on developer-reported compilation and the agreed minimal checks: 204 success, 500 failure, and timeout. Worker wiring and database outcome coordination remain Task 4; M2 as a whole remains incomplete. See [CURRENT.md](../CURRENT.md) for reported evidence and limitations.
