# Current state

## M2 Task 4 implemented - developer reports working, 15 December 2026

The developer reports having checked the worker and that it works as intended. Exact requests, SQL output, transaction-boundary observations, and persistence-failure results were not individually supplied; do not infer those specific results or full merge readiness from the general report.

M3 design follow-up: recorded [execution timing and history](docs/decisions/0002-m3-execution-timing-and-history.md) as Proposed. Keep a single jobs table with current status; consider execution timestamps in M3's required attempt history. Separate queued/running storage is unnecessary for current requirements. A general from/to/timestamp audit is an optional alternative if every transition needs auditing, not a replacement for delivery attempt outcomes. Exact schema and timestamp boundaries await M3 approval; no M3 code or migration was added.

Task 3: The developer verified that HTTP 204 succeeds and HTTP 503, connection refusal, and a delayed response beyond the timeout fail.

Added worker/JobWorker with constructor injection, conditional on durable-jobs.worker.enabled=true (default false). Enabled Spring scheduling and configured durable-jobs.worker.poll-delay=2s. Each fixed-delay poll calls claimNext exactly once, returns if empty, synchronously delivers the claimed stored JSON, and calls complete with SUCCEEDED or FAILED. There is no transaction on the worker or poll method: claim commit precedes delivery, and completion runs in a separate service transaction. A claim exception, including commit failure, logs a safe failure type and returns before any webhook is sent. Completion logs the UUID, outcome, and updated/zero_rows/failed persistence result; no payloads, exception messages, or stack traces are logged by the worker. Completion failure or zero rows does not replay delivery.

Fixed delay starts the next poll after the previous invocation has finished and waited 2s. There is one synchronous delivery at a time in this worker, with no async dispatch, executor, locking, retry, or recovery added. A crash or failed completion can leave RUNNING stuck; external delivery may have succeeded even when persistence fails. No multi-process claim or exactly-once guarantee is asserted.

Agent verification: source/diff review and git diff --check passed with line-ending conversion warnings. No Maven, application, receiver, SQL, or PostgreSQL checks were run by the agent. API, schema, existing execution/client code, and test sources are unchanged. No tests were added or modified. The developer subsequently reported the worker functioning as intended; individual acceptance observations remain unrecorded as noted above. Stop here for review; full M2 acceptance is not yet recorded as complete.

### Minimal Task 4 manual checks

Use the separate experiment database and the existing local receiver. Run `.\mvnw.cmd -DskipTests compile`. Start with normal database environment settings using `.\mvnw.cmd spring-boot:run`; the worker is disabled by default. Submit one job through the existing POST API: expect QUEUED and no receiver call. Restart with `$env:DURABLE_JOBS_WORKER_ENABLED = 'true'` set in the launching terminal: expect that job to reach SUCCEEDED with receiver 204 and an updated persistence log. Set the receiver to 503, submit another job, and expect FAILED. No scratch client call is needed; the scheduler now invokes the real flow.

For the milestone transaction check, pause at WebhookClient.deliver with an IntelliJ breakpoint configured to suspend only the worker thread. A separate SQL connection should see the job RUNNING, and debugger evaluation of `org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()` should be false. Resume delivery and inspect the final status with `SELECT id, status FROM jobs WHERE id = '<UUID>'::uuid;`. Keep receiver evidence and the final state. After checking, stop the app and remove the local enabling override with `Remove-Item Env:DURABLE_JOBS_WORKER_ENABLED` if desired.

Persistence failure paths still need review evidence: a failed claim must produce no receiver call; completion zero rows or a completion exception must log the UUID/result without resending. No faults were introduced to demonstrate these paths. Do not infer their runtime verification from happy-path delivery.

## M2 Task 3 complete - developer-reported smoke checks, 15 December 2026

The developer reports compilation and all three agreed minimal delivery checks passed: `.\mvnw.cmd -DskipTests compile` succeeded; receiver 204 returned true; receiver 500 returned false; and a 3-second receiver delay returned false around the configured 2-second deadline. The later Task 4 handoff above additionally reports 503 and connection refusal failing. These are developer-reported results; raw output and exact timings were not supplied. The scratch constructs properties directly, so Spring property binding is not separately demonstrated by these checks. No automated test pass result is inferred from compilation with tests skipped. This completes the agreed Task 3 smoke verification; Task 4 is now authored as recorded above.

Tasks 1–2: The developer reports Flyway V2 applied in PostgreSQL and preserved an existing QUEUED row. Runtime verification of Java claim and completion is pending Task 4.

This handoff supersedes the earlier interpretation of "verified everything" as covering Java execution operations. No runtime claim/completion result is established by the migration observation.

Added webhook/WebhookProperties as immutable constructor-bound configuration and registered it with EnableConfigurationProperties on DurableJobsApplication. application.properties defaults to http://127.0.0.1:8081/webhook, a 1s connect timeout, and a 2s read timeout. Missing/invalid HTTP URL or nonpositive timeouts fail construction. These are operator settings; each delivery uses the one configured URL.

WebhookClient is a constructor-injected singleton component that builds one reusable Java 21 HttpClient, disables redirects, posts the stored JSON unchanged as UTF-8 with Content-Type application/json, and discards response bodies. deliver returns true only for a completed 2xx response; other statuses, connection/I/O failures, and timeouts return false. The read timeout is a deadline for the full exchange, including connection time and discarded response-body consumption, rather than an idle interval between bytes. The separate connect timeout applies when opening a connection. Timeout/interruption cancels the pending exchange; interruption restores the interrupt flag. There is no client logging of payloads, response bodies, or exceptions.

Simplicity follow-up: added the developer's milestone-focused simplicity guidance to AGENTS.md. Removed WebhookClient's AutoCloseable implementation, close method, and PreDestroy hook; no current caller requires explicit lifecycle control. Combined identical timeout/execution-failure handling. Retained the future-based bounded wait and cancellation because Java 21 request timeout alone does not cover a stalled response body. Delivery behavior and configured limits are unchanged; the scratch example below no longer uses try-with-resources. The developer subsequently reported the minimal checks above passed. AGENTS.md now also requires minimal, proportional verification that still covers necessary behavior.

The client has no repository dependency, transaction annotation, retry loop, scheduler wiring, or debug endpoint. Task 4 must coordinate claim commit, HTTP outside a transaction, and completion. M1 API, execution service, migrations, pom.xml, and tests are unchanged by Task 3. No test was added or modified.

Agent verification: source/diff review and git diff --check only (passed with line-ending conversion warnings). No Maven, receiver, HTTP request, app, or database check was executed by the agent. Developer compilation and delivery results are recorded above. Stop after Task 3; do not proceed to Task 4 without the developer's instruction.

### Task 3 manual invocation without repository files

Run `.\mvnw.cmd -DskipTests compile` yourself. In IntelliJ, create a Java scratch file (stored outside the repository) and select the durable-jobs module classpath. With a local receiver listening on 127.0.0.1:8081/webhook, run:

```java
import com.omkar.durablejobs.webhook.WebhookClient;
import com.omkar.durablejobs.webhook.WebhookProperties;
import java.net.URI;
import java.time.Duration;

class Scratch {
    public static void main(String[] args) {
        var properties = new WebhookProperties(
                URI.create("http://127.0.0.1:8081/webhook"),
                Duration.ofSeconds(1), Duration.ofSeconds(2));
        var client = new WebhookClient(properties);
        System.out.println(client.deliver("{\"event\":\"manual.check\"}"));
    }
}
```

If a receiver is needed, open `jshell --add-modules jdk.httpserver` in another terminal and paste this in-memory receiver. It logs only safe request metadata, never payload contents:

```java
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8081), 0);
server.createContext("/webhook", exchange -> {
    var bytes = exchange.getRequestBody().readAllBytes();
    System.out.println("Content-Type=" + exchange.getRequestHeaders().getFirst("Content-Type") + ", bytes=" + bytes.length);
    exchange.sendResponseHeaders(204, -1);
    exchange.close();
});
server.start();
```

The agreed minimum is compilation plus three scratch/receiver checks: 204 returns true, 500 returns false, and a 3-second delay returns false around 2 seconds. To vary this basic receiver, remove its context and register a handler returning 500 or sleeping 3 seconds before returning 204; the controllable JShell receiver supplied in chat used status and delayMs variables for this. The developer reports all three checks passed. The earlier extended checklist is no longer required for this slice. Redirect behavior, connection-timeout timing, and stalled-body handling were not separately reported as exercised. A timeout does not prove that the receiver performed no action. Task 4 will verify the integrated claim, delivery, and completion flow.

## M2 combined Tasks 1-2 implemented - Java runtime verification pending Task 4

Earlier the developer reported "done verified everything good job" for this slice. The Task 3 handoff above narrows that evidence to Flyway V2 application and preservation of an existing QUEUED row. Java claim/completion runtime verification remains pending Task 4. M2 as a whole remains incomplete.

Developer style preference (supersedes the earlier restriction): use normal, idiomatic Java and Spring Boot. Use lambdas, Optional, streams, method references, and concise expressions when they improve readability; avoid clever or overly compact code. Preserve behavior and functionality during readability changes. Do not simplify Java practices solely for learning; the developer will request explanations as needed. There is no M4 restriction on concise syntax. JobExecutionService.claimNext retains its readable explicit flow and QueuedJobView projection; complete directly returns whether the guarded update affected one row. The developer's explicit null-ID check and repository query edits remain intact. This readability update changes no intended behavior; diff checking passed. The latest developer verification report is recorded above.

Approved scope: extend execution states and add transactional claim/completion persistence operations. Confirmed this checkout contains M1 submission and UUID lookup. Added V2__allow_execution_statuses.sql to replace jobs_status_check with QUEUED, RUNNING, SUCCEEDED, and FAILED; V1 and existing rows are left intact. JobStatus now matches V2. No entity setters or UUID-generation changes were introduced.

JobRepository selects the first matching status ordered by created_at then UUID, projecting only ID and stored JSON through QueuedJobView. Its guarded claim and completion updates return row counts. Bulk updates flush before executing and clear the persistence context afterward so previously managed entities do not retain stale status; callers must account for that clearing if joining a wider transaction.

The concrete, constructor-injected JobExecutionService has two public transactional methods. claimNext selects one QUEUED candidate and updates only that UUID while still QUEUED; only a one-row update produces an immutable ClaimedJob(UUID, stored JSON). No candidate or a zero-row update returns empty, without a retry loop. complete rejects null/nonterminal outcomes, accepts only SUCCEEDED or FAILED, and returns true only for a one-row update from RUNNING; missing IDs and non-RUNNING rows return false. Null IDs are rejected. ClaimedJob is a two-field record; a builder was unnecessary.

Transactions use Spring's default REQUIRED propagation. Call the injected Spring proxy: without an enclosing transaction it commits before returning to the caller; with an enclosing transaction commit waits for the outer boundary. Commit errors propagate. There is no worker, scheduler, HTTP call, retry, lease recovery, or new API entry point in this slice. A lost candidate race can return empty while other queued jobs exist. No reproducible PostgreSQL concurrency evidence was supplied with the developer's successful slice verification report.

Verification performed by the agent: source/diff review only; git diff --check passed with line-ending conversion warnings. No Maven, application startup, SQL, or database execution was performed by the agent. No test was added or modified, as explicitly requested. Existing tests do not cover the new claim/completion behavior. The latest developer handoff confirms migration application and row preservation; Java runtime checks remain pending Task 4. M1 API code, Job entity, UUID generation, V1, and test sources are unchanged in Tasks 1-2. Earlier staged documentation changes were preserved without staging or committing these edits.

### Developer verification for this slice

The following checklist is retained for reproducibility. Only migration application and existing QUEUED row preservation are developer-reported observations; Java runtime checks remain pending Task 4. The checklist describes expected observations, not captured execution output.

Use a separate experiment database (durable_jobs_test), following README credential setup. Before startup, note existing rows and V1 checksum. Run `.\mvnw.cmd clean package`, then start with DB_URL selecting that database, DB_USER/DB_PASSWORD set to its test credentials, and `.\mvnw.cmd spring-boot:run`. Expect V2 application and Hibernate validation without changing existing row contents. Database tests remain opt-in; do not treat skipped tests as passing.

Inspect with SQL:

```sql
SELECT current_database();
SELECT installed_rank, version, description, checksum, success
FROM flyway_schema_history ORDER BY installed_rank;
SELECT pg_get_constraintdef(oid)
FROM pg_constraint
WHERE conrelid = 'jobs'::regclass AND conname = 'jobs_status_check';
SELECT id, status, payload, created_at FROM jobs ORDER BY created_at, id;
```

Expect the experiment database, successful V1 and V2 history with unchanged V1 checksum, and a status constraint containing all four states. Compare existing rows with the pre-start snapshot. M1 POST should still produce a QUEUED job and GET should still return stored fields.

No HTTP endpoint invokes execution operations yet. For manual service checks, invoke the Spring-managed JobExecutionService proxy through an IDE/debug harness, outside an enclosing transaction, and inspect rows afterward. In the separate database, arrange queued rows with distinct timestamps and a timestamp tie; compare each claim with `SELECT id, payload FROM jobs WHERE status = 'QUEUED' ORDER BY created_at, id LIMIT 1` immediately beforehand. Expect matching ID/stored JSON and committed RUNNING. With no queued rows, expect empty. Complete separate claimed jobs with SUCCEEDED and FAILED; expect true and the matching stored state. Repeating completion, completing a QUEUED/missing UUID, or attempting to claim an already transitioned candidate must not change that row. Invalid outcomes (QUEUED, RUNNING, null) must throw without an update. A competing transition between selection and update should yield empty on a zero-row claim; this race is not demonstrated by this source review. Commit failures must propagate rather than yield a successful service return. Do not add an execution endpoint or intentional fault as part of this verification slice.

Stop here for developer review; no next M2 task is authorized by this implementation.

## M1 complete - developer-reported acceptance, 15 December 2026

M1 durable submission and UUID lookup are implemented and all M1 functional acceptance checks are complete based on the developer's reports. On 14 December, the developer reported the discussed checks working except failed-commit verification. On 15 December, the developer explicitly confirmed that a failed commit returned a generic 500, no 202/Location, and left no persisted job. This closes the remaining functional acceptance check in docs/ROADMAP.md.

These are developer-reported observations, not agent-executed runtime tests. Individual requests, commands, logs, byte measurements, and automated test pass/skip counts were not supplied. Functional acceptance, automated test execution, and developer understanding remain separate evidence.

## M1 acceptance evidence

| Check | Recorded outcome | Evidence |
|---|---|---|
| Foundation review and M1 approval | Foundation verified locally; M1 explicitly approved | Earlier developer report |
| Migration and schema | Flyway applied V1; SQL showed approved columns and constraints | Earlier Task 2 developer report |
| Build and startup | Working | Developer report, 14 December |
| Submission | POST returns 202, Location, UUID, QUEUED, payload, and timestamp | Developer report, 14 December |
| Durable persistence | SQL row matches; GET after restart returns the same persisted fields | Developer report, 14 December |
| Input validation | Invalid input rejected without insertion; empty/nested objects accepted; exact 65,536/65,537 compact UTF-8 byte boundary checked | Developer report, 14 December; individual measurements not supplied |
| Lookup | Existing UUID returns 200; missing UUID returns 404 including requested UUID; malformed UUID rejected | Developer report, 14 December and lookup follow-up |
| Failed commit | Generic 500, no 202/Location, no persisted job | Explicit developer confirmation, 15 December |

## Markdown discrepancy review - 15 December 2026

Reviewed all seven Markdown files in the checkout, including hidden-file discovery: AGENTS.md, CURRENT.md, README.md, docs/ROADMAP.md, docs/API.md, docs/ARCHITECTURE.md, and docs/decisions/0001-postgresql-as-queue.md. Cross-checked implementation claims against pom.xml, application settings, M1 Java sources, V1, and both test classes. No docs/archive directory was present during this review.

| Discrepancy | Resolution |
|---|---|
| Active documents still called failed-commit verification and M1 functional acceptance pending | Updated all affected documents using the developer's 15 December confirmation |
| CURRENT.md mixed historical claims of no endpoints, pending contract choices, and unimplemented approved layers with the completed implementation | Consolidated current status and retained relevant historical evidence below |
| Historical CURRENT.md instructions still asked to repeat checks already reported complete | Replaced with a single acceptance evidence table |
| Historical claim that SQL logging was suppressed conflicted with spring.jpa.show-sql=true | Corrected the description: selected logger categories are disabled, but SQL can still print directly |
| Earlier repository test targeted the development database without opt-in | Previously resolved in source on 14 December; both tests now select durable_jobs_test, require test credentials and RUN_DB_TESTS=true, and assert database identity |
| Functional results could be confused with automated test results or merge readiness | Kept those evidence categories explicit and separate |

Documentation discrepancies identified in this review are resolved. Documentation validation: git diff --check passed with line-ending conversion warnings only; a final search found no stale claims that M1 acceptance or failed-commit verification remains pending. AGENTS.md remains the working agreement and needed no change. This documentation review did not execute Maven, the app, PostgreSQL, Postman, or SQL, and did not modify application code, tests, configuration, or migrations.

## Current implementation

POST /api/jobs and GET /api/jobs/{id} use the approved controller/service/DTO/repository/entity structure. JSON objects are validated and compact UTF-8 payloads are limited to 65,536 bytes. JPA generates UUIDs; new jobs use QUEUED and an application timestamp truncated to microseconds. The public create implementation is transactional; the controller builds 202 only after the service proxy returns. Missing-job errors include the requested UUID in canonical lowercase. See docs/API.md and docs/ARCHITECTURE.md.

V1 defines jobs with id uuid PRIMARY KEY, payload jsonb NOT NULL constrained to a JSON object, status varchar(20) NOT NULL constrained to QUEUED, and created_at timestamptz NOT NULL. There are no database defaults, execution/retry fields, seed rows, extensions, or indexes beyond the primary key. The entity preserves GenerationType.UUID and name-based VARCHAR status mapping. JobRepository extends JpaRepository<Job, UUID>; the service maps the entity returned by save.

Application settings bind to 127.0.0.1:8080. The .env import is commented out; configure DB_PASSWORD and any DB_URL/DB_USER overrides in the launching environment or IDE. Hibernate/database logger categories are disabled, but spring.jpa.show-sql=true can print SQL directly. No payload bind-value logging was verified by this review.

Both database tests require RUN_DB_TESTS=true, explicitly select jdbc:postgresql://localhost:5432/durable_jobs_test, require TEST_DB_USER/TEST_DB_PASSWORD without development-credential fallbacks, and assert current_database() is durable_jobs_test. Flyway uses the test datasource. The repository test saves and flushes, clears the persistence context, reloads the generated UUID, checks fields/JSON and native database values, then rolls back test data. Flyway migrations are not rolled back. Main application settings still default to durable_jobs, subject to DB_URL overrides. These test-configuration findings are based on source inspection.

## Retained verification history and evidence limits

- On 10 December, .\mvnw.cmd -B clean test-compile returned BUILD SUCCESS for the sources at that time on Java 21. This does not establish a current automated test result.
- Earlier Task 2 reports confirmed build/startup, V1 application, approved schema constraints, and initially zero jobs. Exact commands, dates, and logs were not supplied.
- On 14 December, the agent aligned the repository test with the separate-database opt-in convention, added identity assertions to both tests, and updated README instructions. No production code or database was changed in that fix.
- That slice's git diff --check passed with a line-ending warning. The agent's .\mvnw.cmd -B test attempt failed before compilation with `Cannot index into a null array` and `Cannot start maven from wrapper`. No standalone mvn was on PATH; Java reported 21.0.10. Test environment variables were unset. No tests executed in that attempt.
- Latest automated compilation, two-test pass/skip counts, and runtime execution of the corrected test-database identity assertions remain unrecorded. The developer's functional acceptance report does not establish those results.

For a separate automated-test record, the developer can run .\mvnw.cmd test with RUN_DB_TESTS unset (expect both database tests skipped), then with RUN_DB_TESTS=true and test credentials (expect both tests passing against durable_jobs_test). Record actual outcomes; skipped tests are not passing tests.

## Learning evidence and next milestone

M1 functional acceptance is complete. Merge readiness under AGENTS.md is not yet established: evidence of the developer explaining the flow/key classes, identifying three failures, understanding the tests, making a small modification, and debugging an opt-in deliberately introduced fault in isolation is not fully recorded. The earlier UUID mapping modification is recorded; the remaining learning evidence must not be inferred from passing functional checks. The confirmed failed-commit result alone does not establish the separate isolated-debugging exercise. No intentional fault was introduced during this review.

The developer can inspect the documentation diff and decide on commits. M2 Tasks 1-2 have migration application and row preservation reported. Task 3 outbound delivery passed the agreed minimal checks based on the developer's report. Task 4 worker flow is reported working; specific transaction-boundary and persistence-failure observations remain unrecorded. M3 timing/history is a documentation proposal awaiting design approval. No retry, concurrency, or exactly-once guarantees are established by these M2 reports.
