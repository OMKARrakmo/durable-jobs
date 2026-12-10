# Architecture

## Foundation

One Spring Boot process runs on the host and connects to PostgreSQL. The developer runs a local PostgreSQL installation. Spring Data JPA will manage persistence, Hibernate validates mappings at startup, and Flyway owns schema changes. Add versioned SQL files under `src/main/resources/db/migration/` after the relevant schema is approved. Leave applied migrations intact.

The application entry point is in `com.omkar.durablejobs`, the root for component, entity, and repository scanning. Grow packages by feature: `job` for submission, lookup, and persistence in M1; `worker` for execution coordination and `webhook` for outbound delivery in M2. Place tests under the corresponding package in `src/test/java`.

## Planned execution

1. The submission service persists a job in a transaction. A successful commit permits an acceptance response.
2. A worker claims available work and commits. It sends the webhook to a configured local receiver with a bounded timeout outside the database transaction.
3. A separate transaction records the outcome. M3 adds attempt history and scheduled retries. M4 verifies exclusive claiming across processes.

An HTTP timeout can leave the delivery outcome unknown. A worker crash after claiming can leave a job stuck. A crash after receiver success can leave the database behind the external effect. V1 offers no exactly-once delivery guarantee.

## Decisions

[PostgreSQL as the queue](decisions/0001-postgresql-as-queue.md) records the storage choice. Record transaction boundaries during M2 and the database claiming strategy during M4.
