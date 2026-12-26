# 0003 Execution transaction boundaries

**Status** Accepted and implemented for webhook delivery execution.

**Context** A claimed job must be durable before an external webhook is sent. HTTP can be slow or fail, and its external effect cannot be rolled back by PostgreSQL.

**Options** Keep one transaction open across claim, HTTP, and completion, or commit the claim, perform HTTP outside a transaction, and commit completion separately.

**Decision** `JobExecutionService.claimNext` commits `RUNNING` and the open attempt before its proxy returns to the nontransactional `JobWorker`. A failed claim commit prevents delivery. The worker calls `WebhookClient` synchronously, then calls `JobExecutionService.complete`. Completion first updates the job only if its UUID, `RUNNING` status, and current attempt UUID match. This update acquires the job row lock and clears ownership as the job leaves `RUNNING`. Zero updated rows returns `STALE` without writing the attempt. One updated row is followed by an update of the exact open attempt; failure rolls both writes back. Lease expiry makes the job eligible for recovery but does not by itself reject completion. The worker logs an applied decision after completion commits. A completion exception ends the poll without replaying the webhook.

**Consequences** Database transactions remain short and release database resources before the network wait. A crash or failed outcome commit can leave `RUNNING` stuck, even after a receiver acted. A receiver that acted before a retryable error or timeout may receive the payload again. Retry scheduling follows [ADR 0002](0002-execution-timing-and-history.md). Default `REQUIRED` propagation relies on this worker having no enclosing transaction.

**Verification** [VERIFICATION.md](../VERIFICATION.md#submission-execution-and-retries) records execution and transaction-boundary checks; lease and ownership-checked completion checks are in [VERIFICATION.md](../VERIFICATION.md#worker-crash-recovery).
