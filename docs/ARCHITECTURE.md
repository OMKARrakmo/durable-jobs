# Architecture

## Foundation

One Spring Boot process runs on the host and connects to PostgreSQL. The developer runs a local PostgreSQL installation. Spring Data JPA manages persistence, Hibernate validates mappings at startup, and Flyway owns schema changes. Add versioned SQL files under `src/main/resources/db/migration/` after the relevant schema is approved. Leave applied migrations intact.

The application entry point is in `com.omkar.durablejobs`, the root for component, entity, and repository scanning. Grow packages by feature: `job` for submission, lookup, and persistence in M1; `worker` for execution coordination and `webhook` for outbound delivery in M2. Place tests under the corresponding package in `src/test/java`.

## Execution flow (M1 verified by developer; M2 wired, integrated verification pending)

1. The submission service persists a job in a transaction. A successful commit permits an acceptance response.
2. A worker claims available work and commits. It sends the webhook to a configured local receiver with a bounded timeout outside the database transaction.
3. A separate transaction records the outcome. M3 adds attempt history and scheduled retries. M4 verifies exclusive claiming across processes.

An HTTP timeout can leave the delivery outcome unknown. A worker crash after claiming can leave a job stuck. A crash after receiver success can leave the database behind the external effect. V1 offers no exactly-once delivery guarantee.

## Decisions

[PostgreSQL as the queue](decisions/0001-postgresql-as-queue.md) records the storage choice. Record transaction boundaries during M2 and the database claiming strategy during M4.

[M3 execution timing and history](decisions/0002-m3-execution-timing-and-history.md) is Proposed: retain a single jobs table for current state and consider per-attempt timing with retry history. Separate queued/running tables and a general transition audit are not required by the current scope. Exact schema and timestamp boundaries await approval.

## M1 package ownership and transaction boundary

Under `com.omkar.durablejobs`, `job/controller/JobController` owns HTTP status and Location construction; `job/dto` owns request/response records. `job/service/JobService` exposes create and lookup, and `job/service/impl/JobServiceImpl` owns payload validation, explicit JSON/entity mapping, and the application timestamp. Existing `job/entity` and `job/repository` own persistence. `common/exception` owns safe error responses and missing-job handling. Dependencies use constructor injection.

The public implementation `create` method is `@Transactional`. The controller calls the injected service proxy; commit occurs after the method body returns but before the proxy returns to the controller. No commit exception is swallowed and no acceptance response is built before that return. Lookup maps the persisted entity explicitly. On 15 December 2026, the developer confirmed failed-commit behavior: generic 500, no 202/Location, and no persisted job.

The developer reported successful submission, SQL lookup, and retrieval across restart on 14 December 2026. Together with the 15 December failed-commit confirmation, this completes M1 functional acceptance based on developer reports; runtime logs and latest automated test results were not supplied. Job.payload holds serialized JSON in a Java String mapped to PostgreSQL jsonb; DTOs use Jackson JsonNode so API payloads remain JSON objects. Status is mapped by name to VARCHAR, and GenerationType.UUID is preserved.

## M2 claim and completion persistence (Tasks 1-2)

V2 replaces the V1 status check with QUEUED, RUNNING, SUCCEEDED, and FAILED, preserving existing rows and leaving V1 unchanged. JobExecutionService is a concrete service in job/service. Its public transactional claimNext method selects the oldest QUEUED candidate by created_at and then UUID using a read-only ID/payload projection. A guarded update changes only that candidate from QUEUED to RUNNING. Exactly one affected row returns a ClaimedJob record with UUID and stored JSON; no candidate or zero affected rows returns empty without retrying another candidate.

The public transactional complete method accepts only SUCCEEDED or FAILED and updates only RUNNING rows, returning whether one row changed. Missing/non-RUNNING rows return false; null IDs and invalid outcomes are rejected. Repository bulk updates flush pending changes and clear the persistence context to avoid stale managed state. Neither operation adds entity setters or changes M1 submission/lookup or UUID generation.

Both methods use default REQUIRED propagation and must be called through the Spring proxy. With no outer transaction, commit precedes the proxy's successful return; an existing outer transaction defers commit until its boundary. These operations contain no external HTTP. Task 4's nontransactional JobWorker calls the proxy so the claim commits before delivery begins. A race can return empty even with other queued work, and a crash after a committed claim can leave RUNNING stuck. The latest developer handoff confirms Flyway V2 application in PostgreSQL and preservation of an existing QUEUED row. Java claim/completion runtime verification remains pending the integrated Task 4 checks; no concurrency guarantee is inferred. Tests were left unchanged at the developer's request.

## M2 outbound webhook client (Task 3)

webhook/WebhookProperties binds durable-jobs.webhook settings through EnableConfigurationProperties on the application class. Local defaults are http://127.0.0.1:8081/webhook, 1s connect timeout, and 2s read timeout. WebhookClient receives these immutable settings through its constructor and builds a reusable JDK HttpClient with redirect following disabled. It posts the stored JSON directly as UTF-8 application/json and discards the response body. A completed 2xx response returns true; other statuses, connection/I/O failures, and timeouts return false. The read timeout bounds the entire exchange, including connection time and body consumption; it is not a per-byte idle timeout. Interrupted delivery cancels the exchange, restores the interrupt flag, and returns false. The bounded future wait covers stalled response bodies on Java 21; there is no custom shutdown hook or close method. Payloads, response bodies, and exceptions are not logged by this component.

The client owns no database work or transaction boundary. Task 4 will coordinate calls after a committed claim and before a separate completion transaction. No scheduler, execution caller, endpoint, retry policy, or database update was added in Task 3. The developer reports compilation and the agreed minimal delivery checks passed: 204 success, 500 failure, and a 3-second receiver delay returning failure around the 2-second deadline. The scratch constructs properties directly; Spring property binding and the integrated worker flow are not established by these checks. Tests are unchanged. See CURRENT.md for the evidence record.

## M2 scheduled worker (Task 4)

Spring scheduling is enabled on the application. worker/JobWorker is created only when durable-jobs.worker.enabled=true; the local default is false. Its scheduled poll uses durable-jobs.worker.poll-delay=2s as a fixed delay after the previous invocation completes. It claims once, returns if empty, synchronously sends the stored JSON through WebhookClient, then completes with SUCCEEDED or FAILED. It uses constructor injection and no transaction annotation or asynchronous dispatch. Claim and completion transactions belong to the injected JobExecutionService proxy, with HTTP between them.

A claim exception returns before delivery, including when commit fails. Completion logs only the UUID, requested outcome, and persistence result (updated, zero_rows, or failed); exception logs include only the exception class, without messages or stack traces. Completion failure does not trigger delivery replay. There is no lease recovery or retry, so failed completion or a crash can leave a job RUNNING. The developer reports the worker flow working as intended; detailed transaction-boundary and persistence-failure observations were not supplied. The standalone client has developer-reported checks for 204, 503, refusal, and delayed responses. API, schema, and tests are unchanged in Task 4.
