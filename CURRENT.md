# Current state

## Latest status - developer report, 14 December 2026

M1 durable submission and UUID lookup are implemented. The developer reports that everything in the discussed verification checklist is checked and working except the transaction/failed-commit check. This records developer-reported results, not agent-executed tests or captured logs.

- Reported working: build/startup, POST 202 and Location, SQL row lookup, retrieval after restart, matching persisted fields, invalid-input rejection without insertion, existing-job lookup, and missing-job 404 including the requested UUID.
- The report covers the discussed payload checks, including empty/nested objects and the exact 65,536/65,537 UTF-8 byte boundary. Individual requests, measurements, commands, logs, and automated test pass/skip counts were not supplied.
- Earlier V1 migration/schema observations and the developer's GenerationType.UUID mapping change are retained in the historical notes below. The latest submission/retrieval report provides functional persistence evidence; it does not establish a particular integration-test result.
- Still pending: deliberately fail a transaction at commit and verify a generic 500, no 202/Location, and no persisted job. Successful POST, SQL lookup, and restart retrieval do not demonstrate the failed-commit path.
- Developer-understanding evidence remains separate: flow/key classes, three failures, test understanding, small modification, and opt-in isolated fault debugging are not all recorded. Full M1 acceptance and merge readiness remain pending.

## Current implementation and checkout details

The approved controller/service/DTO/repository/entity structure provides POST /api/jobs and GET /api/jobs/{id}. JSON objects are validated and compact UTF-8 payloads are limited to 65,536 bytes. JPA generates UUIDs; new jobs use QUEUED and an application timestamp truncated to microseconds. The public create implementation is transactional; the controller builds 202 only after the service proxy returns. Missing-job errors include the requested UUID. See docs/API.md and docs/ARCHITECTURE.md.

Application settings bind to 127.0.0.1:8080. The .env import is currently commented out, so configure DB_PASSWORD and any DB_URL/DB_USER overrides in the launching environment or IDE. Hibernate/database logger categories are disabled, but spring.jpa.show-sql is currently true and can print SQL directly. These settings were inspected, not changed in this documentation update.

Both JobRepositoryIntegrationTests and DurableJobsApplicationTests now require RUN_DB_TESTS=true and explicitly target durable_jobs_test using required TEST_DB_USER/TEST_DB_PASSWORD placeholders without development-credential fallbacks. Each asserts SELECT current_database() returns durable_jobs_test. Flyway has no separate connection configured and uses the selected test datasource; test transaction rollback does not undo migrations. Main application properties are unchanged and default to durable_jobs, subject to DB_URL overrides. These are source-inspection findings, not verified runtime connections.

### Test database configuration fix - 14 December 2026

The test configuration discrepancy is resolved in source. Previously, the repository test's inline SpringBootTest properties explicitly selected durable_jobs and DB_USER/DB_PASSWORD, with no opt-in annotation. Aligned those properties and its guard with the startup test. Added database identity assertions to both tests and updated README test instructions. No production code, mappings, repository implementation, migrations, or databases were modified. Runtime verification remains pending as recorded below.

Agent verification: git diff --check passed (only a line-ending conversion warning). Attempted `.\mvnw.cmd -B test`; the wrapper failed before compilation with `Cannot index into a null array` and `Cannot start maven from wrapper`. No standalone mvn is available on PATH; Java reports version 21.0.10. TEST_DB_USER, TEST_DB_PASSWORD, and RUN_DB_TESTS are unset in this session. No tests executed; compilation, skip counts, live database identity, and Flyway execution remain pending. Developer can run `.\mvnw.cmd test` without the flag to check both skips, then with RUN_DB_TESTS=true and test credentials to execute both tests and their database identity assertions. No manual SQL or database changes were performed. M2 remains untouched.

## Next task and M2 boundary

Review and commit the M1 implementation/documentation checkpoint if desired. Next, explain and perform the controlled failed-commit check when the developer is ready; no fault has been introduced. Record its observations separately. M2 still requires approved state/schema changes, worker claiming, a fixed local receiver, bounded HTTP outside transactions, and outcome recording. No M2 implementation is included.

## Historical implementation and verification notes

The notes below retain earlier evidence and pending states as recorded at the time. The latest status above supersedes their current-status claims.

**Stage** The developer reports having verified the foundation locally and has explicitly approved Milestone 1. Task 2 schema checks were reported successful. Task 3 entity, repository, and persistence integration test are authored with execution pending; durable submission is not implemented or verified.

## Present in the checkout

The Java 21 / Spring Boot 4.2.0 application connects to locally installed PostgreSQL through environment-backed settings. Flyway owns migrations and Hibernate validates mappings. `src/main/resources/db/migration/V1__create_jobs.sql` defines the approved jobs table; the developer reports that Flyway applied V1. Detailed API contracts remain pending. The optional startup and repository tests use a separate local test database. Job persistence classes are authored; no job endpoints have been added.

## Verification

The developer reports that the foundation was verified locally. Evidence for each check remains distinct:

- **Build:** On 10 December 2026, `.\mvnw.cmd -B clean test-compile` returned BUILD SUCCESS for the revised application and test sources on Java 21.
- **Application startup:** The developer reports that the application started during Task 2. The exact command, date, and logs have not been supplied.
- **PostgreSQL connection:** The developer reports that Flyway applied V1 and SQL showed the approved columns and constraints, with zero jobs, during Task 2. Exact commands, dates, and logs have not been supplied. The separate database startup test has no recorded result.
- **M1 functional behavior:** Not yet verified. Milestone acceptance checks remain pending.

Developer ownership checks remain pending, separately from build and runtime verification.

**Task 2 build:** The developer reports that the build passed. The exact command, date, and logs have not been supplied. This is separate from the historical build result above.

**Task 3 verification:** Entity mapping, repository, and integration test are authored only. Compilation, application startup with the entity, and execution of the new persistence test are pending. No Maven, application, PostgreSQL, or SQL checks were executed by the agent for this slice. Task 2 observations do not verify Task 3 code.

## Approved M1 choices

The developer approved M1 and selected a layered package structure, a service interface and implementation, a separate repository package, and simple global exception handling. These are approved design choices, not implemented code.

Payload size and error response details remain pending.

## Approved jobs schema

The authored V1 migration creates `jobs` with:

- `id uuid PRIMARY KEY`, generated by Hibernate in the application using `GenerationType.UUID`, with no database default.
- `payload jsonb NOT NULL`, constrained by `jobs_payload_object_check` to `jsonb_typeof(payload) = 'object'`.
- `status varchar(20) NOT NULL`, constrained by `jobs_status_check` to `status IN ('QUEUED')`.
- `created_at timestamptz NOT NULL`, generated by the application.

There are no defaults, indexes beyond the primary key, execution or retry fields, extensions, or seed rows. V1 is unchanged. `JobStatus` contains only `QUEUED`; the authored entity maps it with `EnumType.STRING` and Hibernate's VARCHAR JDBC type to the varchar column, without a PostgreSQL enum type.

## Task 3 persistence mapping and test

`job/entity/Job.java` maps the Hibernate-generated UUID using `@GeneratedValue(strategy = GenerationType.UUID)`, JSON payload text using Hibernate's JSON JDBC mapping to `jsonb`, status to `varchar(20)`, and `Instant createdAt` to `created_at` / `timestamptz`, matching V1 nullability. It has a protected JPA constructor, getters, and a public constructor accepting only payload and Instant that initializes status to `QUEUED`. There is no manual UUID assignment, public setter, or lifecycle callback. `job/repository/JobRepository.java` extends `JpaRepository<Job, UUID>` without custom queries.

`JobRepositoryIntegrationTests` follows the existing `RUN_DB_TESTS=true` opt-in convention and explicitly targets `jdbc:postgresql://localhost:5432/durable_jobs_test` using `TEST_DB_USER` and `TEST_DB_PASSWORD`, with no normal-database fallback. A rollback transaction saves and flushes a job with a nested JSON object and fixed microsecond-precision Instant, captures the generated UUID from the returned entity, asserts it is non-null, clears the persistence context, and reloads using that ID. Assertions verify that the generated ID survives reload, the other fields match, JSON content is equivalent using the existing Jackson 3 library, and a native query confirms JSON object storage and `QUEUED` status. Test data rolls back; Flyway schema migrations are not rolled back by the test transaction. Execution remains pending.

When the service is added, it must build the response from the entity returned by `repository.save(...)`, including its generated ID. No service is implemented in this slice.

## Next small task

Await developer review and locally run Task 3 compilation and opt-in persistence checks against the separate test database. Record the commands and observations when supplied. Before implementing submission and lookup, settle the remaining payload size, response, and validation details. M1 functional acceptance remains pending.

## Task 4 — M1 submission and lookup implemented

This section supersedes earlier statements that endpoints and contract choices are pending; earlier verification evidence above is retained. Added the approved controller, service interface/implementation, DTOs, and common exception classes. POST validates an object payload and compact UTF-8 size of at most 65,536 bytes, uses the existing generated UUID and QUEUED constructor, and creates an application Instant truncated to microseconds. Mapping uses Jackson 3 explicitly and the entity returned by save. The transactional service proxy must return successfully before the controller builds 202 and Location. GET retrieves by UUID. Safe numeric-status/message responses cover 400, 404, and generic 500. Listener settings now specify 127.0.0.1:8080; SQL and database exception logging are suppressed to avoid payload/database-detail disclosure.

The developer's GenerationType.UUID change, name-based VARCHAR status mapping, applied V1 migration, and existing tests are unchanged. Historical V1 and build observations above remain evidence only for the checks reported. No new Java mapping execution result was supplied in this task; the authored mapping and earlier pending checks are retained without promoting them to verified results.

Historical Task 4 observation, superseded by the 14 December test configuration fix: at that time, JobRepositoryIntegrationTests lacked the RUN_DB_TESTS guard and selected durable_jobs using DB_USER/DB_PASSWORD. That configuration has since been corrected. Both database tests now require RUN_DB_TESTS=true, explicitly select durable_jobs_test with TEST_DB_USER/TEST_DB_PASSWORD, and assert the connected database name. Flyway uses the test datasource; repository data rolls back, while migrations do not. With the flag unset, both tests are expected to skip. Runtime pass/skip counts remain unverified because the Maven wrapper failed before compilation; see the current verification record above.

### Pending developer verification

- Review diff and new files; run `.\mvnw.cmd clean package` and `.\mvnw.cmd spring-boot:run`. Expect BUILD SUCCESS and listener on 127.0.0.1:8080. Record any skipped tests as skipped.
- POST the documented order.created object. Expect 202, Location, UUID, QUEUED, payload, and timestamp. Save the response; query `SELECT id, status, payload, created_at FROM jobs WHERE id = '<returned UUID>'::uuid;` in the same database and expect one row.
- Stop with Ctrl+C, restart, and GET Location. Expect 200 with the same UUID, status, JSON content, and timestamp.
- With no other writers, compare `SELECT count(*) FROM jobs;` before and after POSTing `{"payload":null}`. Expect 400 and no count change.
- Generate `[guid]::NewGuid().ToString()` and GET that unknown UUID. Expect 404. Malformed JSON/UUID, scalar/array/missing payload rejection, and empty/nested object acceptance also await checks.
- Exact 65,536-byte acceptance / 65,537-byte rejection and failed-commit verification remain pending. Successful submission and SQL lookup do not verify the failed-commit path.

No Maven, application, Postman, or SQL execution was performed by the agent. No new tests or fixtures were added. Developer-understanding evidence (flow/key classes, three failures, test understanding, small modification, and opt-in isolated fault debugging) remains separate and pending. Merge readiness remains pending.

### Review and M2 handoff

Stop for developer review of Task 4. M1 now provides submission and persisted UUID lookup in source, subject to the pending checks above. M2 still needs approved schema/state changes, worker claiming, a fixed local webhook receiver, bounded HTTP timeouts outside transactions, and outcome recording. No worker, delivery, retries, or concurrency guarantees were implemented here.

## M1 lookup message follow-up

Lookup now passes the requested UUID to JobNotFoundException, which constructs `Job not found: <UUID>`. The dedicated 404 handler returns that message in the existing numeric-status/message body. UUID text is canonical lowercase. Other responses are unchanged; API documentation reflects the change.

Developer verification Done: build and start the app, GET an unknown valid UUID (404 containing that ID), an existing UUID (200), and a malformed UUID (existing generic 400). No Maven or runtime checks were run by the agent. 
