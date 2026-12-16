# Architecture

## Foundation and ownership

One Java 21 / Spring Boot process connects to PostgreSQL. Flyway owns versioned migrations; Hibernate validates mappings. Applied migrations stay intact. [README](../README.md) owns setup, shipped settings, and database-test instructions; [CURRENT.md](../CURRENT.md) owns observed evidence and open checks.

Under com.omkar.durablejobs, job/controller and job/dto own HTTP records and responses. job/service/impl/JobServiceImpl validates and maps submissions. job/entity and job/repository own persistence; job/service/JobExecutionService owns execution transactions. worker/JobWorker coordinates delivery; webhook/WebhookClient and WebhookProperties own outbound HTTP and bound settings. common/exception owns safe API errors. Dependencies use constructor injection.

## Persistence and execution

V1 creates jobs with an application-generated UUID primary key, object-constrained JSONB payload, VARCHAR status, and application-generated timestamptz created_at. V2 replaces only the status constraint to permit the [API states](API.md#lookup-and-execution), preserving existing rows. There are no execution timestamps, attempt fields, or additional indexes beyond the primary key. Job keeps GenerationType.UUID, name-based VARCHAR status mapping, and JSON text in a String.

Submission commits before the controller constructs acceptance. The worker is conditional on its enable flag and uses fixed-delay scheduling. Each poll calls claimNext once; an empty result ends the poll. The repository selects the oldest queued candidate by created_at then UUID using an ID/payload projection. A guarded update changes that UUID only while still queued. One affected row produces an immutable ClaimedJob; zero rows returns empty without trying another candidate.

After the claim proxy returns successfully, the nontransactional worker sends stored JSON, waits for the result, then calls complete with a terminal outcome. Completion updates only a RUNNING row and reports whether one row changed. Null IDs and nonterminal/null outcomes are rejected. Repository bulk updates flush pending changes and clear the persistence context. Both service methods use default REQUIRED propagation; calls from the scheduled worker have no enclosing transaction. See [ADR 0003](decisions/0003-m2-execution-transaction-boundaries.md) for the boundary decision.

A claim exception returns before HTTP. Completion logs job UUID, requested outcome, and persistence result (updated, zero_rows, or failed); failure logs include the exception type without messages or stack traces. Completion failure does not replay delivery.

## Outbound HTTP

WebhookProperties is registered with EnableConfigurationProperties and constructor-bound to an immutable record. It requires an HTTP(S) URL with a host and positive timeouts. The configured URL is an operator setting; validation does not enforce loopback.

WebhookClient builds one reusable JDK HttpClient. It POSTs stored JSON unchanged as UTF-8 application/json, follows no redirects, and consumes/discards response bodies. A completed 2xx response succeeds; other statuses, connection/I/O errors, and timeouts fail. The client starts asynchronous I/O internally, but waits on its future, so delivery is synchronous to the worker. The configured response deadline also bounds body consumption. Timeout/interruption cancels the exchange; interruption restores the flag. The client logs no payloads, response bodies, or exceptions.

## Limits and next design

The worker handles one synchronous delivery at a time within this process. There is no tested multi-process claim guarantee, retry, lease recovery, idempotency, or exactly-once delivery. A crash or failed completion can leave RUNNING stuck; a timeout or persistence failure can leave the external effect uncertain.

M3's next decision covers retryable outcomes, attempt history, backoff, and the attempt cap. [Timing/history ADR 0002](decisions/0002-m3-execution-timing-and-history.md) remains Proposed; M3 implementation has not started. [ADR 0001](decisions/0001-postgresql-as-queue.md) records the storage choice.
