# 0004 PostgreSQL SKIP LOCKED claiming

**Status** Accepted and implemented.

**Context** Non-locking candidate selection allowed two workers to pick the same eligible job. A guarded update stopped duplicate claims, but the losing worker ended its poll without checking another unlocked job.

**Options** Keep the non-locking SELECT with a guarded update (simple, wastes capacity on contention), lock with plain `FOR UPDATE` (blocks behind locked rows), or select with PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` (skips locked rows and claims the next eligible job).

**Decision** Use PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` in native `JobRepository.findClaimCandidatesForUpdate(now)` with `LIMIT 1`, casting `jsonb` payload to text. Eligibility remains `QUEUED` or `RETRY_WAIT` with `next_attempt_at <= :now`, ordered by created time or due time, then UUID. Selection runs inside `JobExecutionService.claimNext()`, holding the row lock through the guarded `claimIfEligible` update, saved `maxAttempts`, attempt numbering, and open-attempt insert. Any insert failure rolls back the claim and releases the lock; success commits before outbound HTTP.

**Consequences** Claiming depends on PostgreSQL locking semantics. Ordering applies only to available rows, with no strict global FIFO or fairness guarantee, and table-level locks can still cause waits. Claiming at most one job per poll preserves the synchronous worker model.

**Verification** PostgreSQL claim-contention, concurrent-capacity, and retry-boundary checks are recorded in [VERIFICATION.md](../VERIFICATION.md#concurrent-claiming).
