# Architecture

## Foundation

One Spring Boot process runs on the host and connects to PostgreSQL. The developer runs a local PostgreSQL installation. Spring Data JPA manages persistence, Hibernate validates mappings at startup, and Flyway owns schema changes. Add versioned SQL files under `src/main/resources/db/migration/` after the relevant schema is approved. Leave applied migrations intact.

The application entry point is in `com.omkar.durablejobs`, the root for component, entity, and repository scanning. Grow packages by feature: `job` for submission, lookup, and persistence in M1; `worker` for execution coordination and `webhook` for outbound delivery in M2. Place tests under the corresponding package in `src/test/java`.

## Execution flow (M1 implemented; M2 persistence authored, delivery planned)

1. The submission service persists a job in a transaction. A successful commit permits an acceptance response.
2. A worker claims available work and commits. It sends the webhook to a configured local receiver with a bounded timeout outside the database transaction.
3. A separate transaction records the outcome. M3 adds attempt history and scheduled retries. M4 verifies exclusive claiming across processes.

An HTTP timeout can leave the delivery outcome unknown. A worker crash after claiming can leave a job stuck. A crash after receiver success can leave the database behind the external effect. V1 offers no exactly-once delivery guarantee.

## Decisions

[PostgreSQL as the queue](decisions/0001-postgresql-as-queue.md) records the storage choice. Record transaction boundaries during M2 and the database claiming strategy during M4.

## M1 package ownership and transaction boundary

Under `com.omkar.durablejobs`, `job/controller/JobController` owns HTTP status and Location construction; `job/dto` owns request/response records. `job/service/JobService` exposes create and lookup, and `job/service/impl/JobServiceImpl` owns payload validation, explicit JSON/entity mapping, and the application timestamp. Existing `job/entity` and `job/repository` own persistence. `common/exception` owns safe error responses and missing-job handling. Dependencies use constructor injection.

The public implementation `create` method is `@Transactional`. The controller calls the injected service proxy; commit occurs after the method body returns but before the proxy returns to the controller. No commit exception is swallowed and no acceptance response is built before that return. Lookup maps the persisted entity explicitly. On 15 December 2026, the developer confirmed failed-commit behavior: generic 500, no 202/Location, and no persisted job.

The developer reported successful submission, SQL lookup, and retrieval across restart on 14 December 2026. Together with the 15 December failed-commit confirmation, this completes M1 functional acceptance based on developer reports; runtime logs and latest automated test results were not supplied. Job.payload holds serialized JSON in a Java String mapped to PostgreSQL jsonb; DTOs use Jackson JsonNode so API payloads remain JSON objects. Status is mapped by name to VARCHAR, and GenerationType.UUID is preserved.

## M2 claim and completion persistence (Tasks 1-2)

V2 replaces the V1 status check with QUEUED, RUNNING, SUCCEEDED, and FAILED, preserving existing rows and leaving V1 unchanged. JobExecutionService is a concrete service in job/service. Its public transactional claimNext method selects the oldest QUEUED candidate by created_at and then UUID using a read-only ID/payload projection. A guarded update changes only that candidate from QUEUED to RUNNING. Exactly one affected row returns a ClaimedJob record with UUID and stored JSON; no candidate or zero affected rows returns empty without retrying another candidate.

The public transactional complete method accepts only SUCCEEDED or FAILED and updates only RUNNING rows, returning whether one row changed. Missing/non-RUNNING rows return false; null IDs and invalid outcomes are rejected. Repository bulk updates flush pending changes and clear the persistence context to avoid stale managed state. Neither operation adds entity setters or changes M1 submission/lookup or UUID generation.

Both methods use default REQUIRED propagation and must be called through the Spring proxy. With no outer transaction, commit precedes the proxy's successful return; an existing outer transaction defers commit until its boundary. These operations contain no external HTTP. Future execution coordination must allow the claim transaction to commit before delivery begins. There is no execution caller or worker in this slice. A race can return empty even with other queued work, and a crash after a committed claim can leave RUNNING stuck. On 15 December 2026, the developer reported all Tasks 1-2 verification successful. Detailed commands/results and reproducible concurrency evidence were not supplied; no concurrency guarantee is inferred. Tests were left unchanged at the developer's request.
