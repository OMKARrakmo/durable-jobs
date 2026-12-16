# 0001 Use PostgreSQL as the job queue

**Status** Accepted for the v1 architecture.

**Context** A solo developer needs to demonstrate durable submission, retry history, and concurrent claiming for one webhook job type.

**Options** Keep queue and job state in PostgreSQL, or introduce a broker alongside the database.

**Decision** Use the job record in PostgreSQL as the queue and state source. Use Spring Data JPA for persistence and Flyway for schema evolution.

**Consequences** Submission has one commit boundary. Polling, scheduling, and claim contention become database concerns. Evaluate concurrency behavior against real PostgreSQL when implementing M4.

**Verification** Milestone evidence and its limits are recorded in [CURRENT.md](../../CURRENT.md). Concurrent claiming remains subject to PostgreSQL verification in M4; this storage decision alone establishes no concurrency guarantee.
