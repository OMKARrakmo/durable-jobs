# Architecture

## Foundation and ownership

One Java 21 / Spring Boot process connects to PostgreSQL. Flyway owns versioned migrations; Hibernate validates mappings. Applied migrations stay intact. [README](../README.md) owns setup, shipped settings, and database-test instructions; [CURRENT.md](../CURRENT.md) summarizes verified outcomes.

Under com.omkar.durablejobs, job/controller and job/dto own HTTP records and responses. job/service/impl/JobServiceImpl validates and maps submissions. job/entity and job/repository own persistence; job/service/JobExecutionService owns execution transactions. worker/JobWorker coordinates delivery; webhook/WebhookClient and WebhookProperties own outbound HTTP and bound settings. common/exception owns safe API errors. Dependencies use constructor injection.

## Persistence and execution

V1 creates jobs with an application-generated UUID primary key, object-constrained JSONB payload, VARCHAR status, and application-generated timestamptz created_at. V2 adds execution states. V3 adds `RETRY_WAIT`, `next_attempt_at`, the saved total attempt budget `max_attempts`, and `job_attempts`. A job has a due time exactly when it is `RETRY_WAIT`. Attempt rows have unique `(job_id, attempt_number)` pairs and record claim time and optional completion results. Job and JobAttempt use generated UUIDs and name-based VARCHAR enums; Job stores JSON text in a String. [ADR 0002](decisions/0002-m3-execution-timing-and-history.md) owns the persistence decision.

Submission commits before the controller constructs acceptance. The worker is conditional on its enable flag and uses fixed-delay scheduling. Each poll calls `JobExecutionService.claimNext` once; an empty result ends the poll. Claim captures one UTC time truncated to microseconds and passes it to both JPQL queries. Selection includes `QUEUED` jobs and `RETRY_WAIT` jobs due at or before that time. It requests one ID/payload projection with `PageRequest.of(0, 1)`, ordered by `createdAt` for queued jobs or `nextAttemptAt` for waiting jobs, then UUID.

The guarded update targets that UUID with the same eligibility rule. Success sets `RUNNING`, clears the due time, and uses `coalesce` to freeze the configured budget only when no budget is saved. The bulk update clears the persistence context, so the service reloads the job and saved budget. It derives the next one-based attempt number from the highest saved attempt number and inserts an open attempt with the captured claim time in the same transaction. Zero updated rows returns empty before attempt insertion. The immutable `ClaimedJob` carries job ID, payload, attempt ID, attempt number, and saved budget.

After the claim proxy commits and returns, the nontransactional `JobWorker` sends the stored JSON once. Immediately after `WebhookClient.deliver` returns, it captures a microsecond-truncated finish time from the UTC `Clock`. It passes `ClaimedJob`, `DeliveryResult`, and that time to a separate transactional `complete` call. Claim failure prevents HTTP. Both service methods use default REQUIRED propagation and rely on the worker having no enclosing transaction. See [ADR 0003](decisions/0003-m2-execution-transaction-boundaries.md).

Completion passes the observed `JobAttemptOutcome`, claimed attempt number, saved budget, and finish time to `RetryPolicy`. It first updates the exact open attempt, matching attempt ID, job ID, attempt number, and absent finish/outcome. It writes the observed outcome, optional HTTP status, safe reason code, and finish time. It then updates the job only while `RUNNING`, writing the decision's status and optional due time together. Either guard failing throws a runtime exception, rolling back any preceding write. These are direct JPQL updates with automatic flush and clear; completion has no pending managed-entity attempt changes that a clear could discard.

Persisted finish times, retry due times, and eligibility comparisons use microsecond precision. Completion returns the decision with the persisted due time; the worker logs it only after the proxy returns successfully. Logs contain job/attempt identifiers, attempt number, outcome, status, due time, and persistence result. Failures include the exception type without messages or stack traces. A completion exception ends the poll without replaying HTTP.

## Outbound HTTP

WebhookProperties is registered with EnableConfigurationProperties and constructor-bound to an immutable record. It requires an HTTP(S) URL with a host and positive timeouts. The configured URL is an operator setting; validation does not enforce loopback.

WebhookClient builds one reusable JDK HttpClient. It POSTs stored JSON unchanged as UTF-8 application/json, follows no redirects, and consumes/discards response bodies. It returns a `DeliveryResult` containing `SUCCEEDED`, `RETRYABLE_FAILURE`, or `PERMANENT_FAILURE`, an optional HTTP status, and an optional safe reason code. `RetryPolicy` converts that observed attempt outcome into the next job state using the remaining budget. The client starts asynchronous I/O internally, but waits on its future, so delivery is synchronous to the worker. The configured response deadline also bounds body consumption. Timeout/interruption cancels the exchange; interruption restores the flag. The client logs no payloads, response bodies, or exceptions.

## Limits and next design

The worker handles one synchronous delivery at a time within this process. A committed `RETRY_WAIT` decision makes the job eligible at its due time; actual delivery waits for a subsequent poll. Success is terminal, permanent failure is terminal, and retryable failure stops when the saved total attempt budget is exhausted. There is no tested multi-process claim guarantee, lease recovery, idempotency, or exactly-once delivery. A crash or failed completion can leave `RUNNING` with an open attempt; a timeout or persistence failure can leave the external effect uncertain.

The retry integration is implemented; [CURRENT.md](../CURRENT.md) records developer-reported manual verification and remaining operational limits. [ADR 0001](decisions/0001-postgresql-as-queue.md) records the storage choice. Concurrent workers and crash recovery remain outside M3 Task 4.
