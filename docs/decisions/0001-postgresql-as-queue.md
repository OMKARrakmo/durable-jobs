# 0001 Use PostgreSQL as the job queue

**Status** Accepted for the v1 architecture.

**Context** A solo developer needs to demonstrate durable submission, retry history, and concurrent claiming for one webhook job type.

**Options** Keep queue and job state in PostgreSQL, or introduce a broker alongside the database.

**Decision** Use the job record in PostgreSQL as the queue and state source. Use Spring Data JPA for persistence and Flyway for schema evolution.

**Consequences** Submission has one commit boundary. Polling, scheduling, and claim contention become database concerns. Evaluate concurrency behavior against real PostgreSQL when implementing M4.

**Verification** The developer reports successful M1 submission, SQL lookup, and retrieval across restart on 14 December 2026. Controlled failed-commit verification remains pending. A reproducible two-worker race remains planned for M4. See CURRENT.md for evidence limitations.

Use these same six headings for future numbered decision records. Mark unsettled decisions Proposed and link superseded decisions to their replacements.
