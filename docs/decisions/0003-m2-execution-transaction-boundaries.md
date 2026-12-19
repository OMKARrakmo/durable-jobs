# 0003 M2 execution transaction boundaries

**Status** Accepted for M2; the transaction boundaries are retained in M3.

**Context** A claimed job must be durable before an external webhook is sent. HTTP can be slow or fail, and its external effect cannot be rolled back by PostgreSQL.

**Options** Keep a transaction open across claim, HTTP, and completion; or commit the claim, perform HTTP without a transaction, then commit the outcome separately.

**Decision** Use the separate boundaries. JobExecutionService.claimNext commits before its proxy returns to the nontransactional JobWorker. The worker synchronously calls WebhookClient, then calls transactional complete for the outcome. A failed claim commit prevents delivery. In M3, completion writes the exact open attempt and guarded job transition together; a rejected guard throws so preceding writes roll back. A completion exception is logged without replaying the webhook. The worker logs the decision only after the completion proxy returns successfully.

**Consequences** Database transactions remain short and do not span network waits. A crash or failed outcome commit can leave RUNNING stuck, even after a receiver acted. Retry scheduling follows [ADR 0002](0002-m3-execution-timing-and-history.md); recovery, idempotency, and exactly-once delivery are not supplied by these boundaries. Default REQUIRED propagation relies on this worker having no enclosing transaction.

**Verification** Developer-reported SQL/debugger observations are recorded only in [CURRENT.md](../../CURRENT.md). This ADR does not establish additional runtime evidence.
