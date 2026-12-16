# 0003 M2 execution transaction boundaries

**Status** Accepted for the shipped M2 implementation.

**Context** A claimed job must be durable before an external webhook is sent. HTTP can be slow or fail, and its external effect cannot be rolled back by PostgreSQL.

**Options** Keep a transaction open across claim, HTTP, and completion; or commit the claim, perform HTTP without a transaction, then commit the outcome separately.

**Decision** Use the separate boundaries. JobExecutionService.claimNext commits before its proxy returns to the nontransactional JobWorker. The worker synchronously calls WebhookClient, then calls transactional complete for the outcome. A failed claim commit prevents delivery; completion failure or zero rows is logged without replaying the webhook.

**Consequences** Database transactions remain short and do not span network waits. A crash or failed outcome commit can leave RUNNING stuck, even after a receiver acted. Recovery, retries, idempotency, and exactly-once delivery are not supplied by this decision. Default REQUIRED propagation relies on this worker having no enclosing transaction.

**Verification** Boundaries are confirmed by source inspection; developer-reported results and missing individual SQL/debugger and persistence-failure observations are recorded only in [CURRENT.md](../../CURRENT.md). This ADR does not establish additional runtime evidence.
