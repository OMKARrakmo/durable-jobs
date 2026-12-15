# 0001 Use PostgreSQL as the job queue

**Status** Accepted for the v1 architecture.

**Context** A solo developer needs to demonstrate durable submission, retry history, and concurrent claiming for one webhook job type.

**Options** Keep queue and job state in PostgreSQL, or introduce a broker alongside the database.

**Decision** Use the job record in PostgreSQL as the queue and state source. Use Spring Data JPA for persistence and Flyway for schema evolution.

**Consequences** Submission has one commit boundary. Polling, scheduling, and claim contention become database concerns. Evaluate concurrency behavior against real PostgreSQL when implementing M4.

**Verification** The developer reported successful M1 submission, SQL lookup, and retrieval across restart on 14 December 2026, then confirmed failed-commit verification on 15 December: generic 500, no 202/Location, and no persisted job. M1 functional acceptance is complete based on these reports. A reproducible two-worker race remains planned for M4. See [CURRENT.md](../../CURRENT.md) for evidence limitations and separate automated-test and learning records.

Use these same six headings for future numbered decision records. Mark unsettled decisions Proposed and link superseded decisions to their replacements.
