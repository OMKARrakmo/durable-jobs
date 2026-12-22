# 0004 M4 PostgreSQL SKIP LOCKED claiming

**Status:** Accepted by the developer for M4 Task 2. Implemented; M4 functional verification is complete based on developer-performed PostgreSQL checks.

## Context

The original candidate SELECT allowed two workers to choose the same eligible job. A guarded update prevented a second successful claim, but the loser ended its poll without checking another job. The required behavior is for B to claim unlocked eligible J2 while A still holds J1's claim lock.

## Options and decision

- Retain the original SELECT and guarded update: simple JPQL, but a lost claim can leave available worker capacity unused for that poll.
- Lock selection with plain `FOR UPDATE`: protects the candidate, but waits for the locked first row.
- Use PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED`: skip conflicting row locks and select the next eligible available candidate.

The developer chose the third option. Native `JobRepository.findClaimCandidatesForUpdate(now)` returns at most one existing ID/payload projection using `LIMIT 1`. Eligibility remains `QUEUED` or `RETRY_WAIT` due at or before the captured application time. Ordering remains created time for queued jobs or due time for waiting retries, then UUID. Casting JSONB payload to text supplies the existing String projection.

## Transaction boundaries

Selection runs inside the existing `JobExecutionService.claimNext()` transaction. Its row lock lasts until that transaction commits or rolls back. The guarded `claimIfEligible` update, saved `maxAttempts`, next attempt numbering, and open-attempt insertion remain together in that transaction. An insertion failure rolls back the job update and attempted insertion and releases the lock. A successful claim commits before HTTP; completion remains a separate transaction.

## Consequences

Candidate selection now depends on PostgreSQL SQL and locking semantics. It preserves ordering among eligible available candidates, but can bypass an earlier locked job and provides no strict global FIFO or fairness guarantee. `SKIP LOCKED` concerns row locks; table-level locks can still cause waits. Claiming at most one job per poll preserves the existing synchronous execution model.

This decision adds no schema changes, recovery, leases, idempotency, or production metrics. Idempotency, recovery, and throughput/fairness measurement belong to later milestones and do not block M4 functional acceptance. Measurement method and criteria remain the developer's decision.

## Verification

[CURRENT.md](../../CURRENT.md#m4-concurrent-workers) owns the developer-reported compile and PostgreSQL observations of claim contention, capacity while HTTP is in progress, and retry timing boundaries. M3's documented rollback evidence is reused. [Developer ownership evidence](../../CURRENT.md#developer-ownership) remains a separate requirement before marking the feature ready to merge. Git review and commits remain the developer's decision.
