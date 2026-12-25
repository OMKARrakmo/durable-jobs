# Architecture

## Foundation and ownership

Java 21 / Spring Boot sender processes share a PostgreSQL jobs database. The local reference receiver uses a separate PostgreSQL database. Flyway owns versioned migrations and Hibernate validates mappings. Applied migrations stay intact. [README](../README.md) owns setup, shipped settings, and database-test instructions. [CURRENT.md](../CURRENT.md) summarizes verified outcomes.

Under com.omkar.durablejobs, job/controller and job/dto own HTTP records and responses. job/service/impl/JobServiceImpl validates and maps submissions. job/entity and job/repository own persistence; job/service/JobExecutionService owns execution transactions. worker/JobWorker coordinates delivery; webhook/WebhookClient and WebhookProperties own outbound HTTP and bound settings. common/exception owns safe API errors. Dependencies use constructor injection.

## Persistence and submission

V1 creates jobs with an application-generated UUID primary key, object-constrained JSONB payload, VARCHAR status, and application-generated timestamptz created_at. V2 adds execution states. V3 adds `RETRY_WAIT`, `next_attempt_at`, the saved total attempt budget `max_attempts`, and `job_attempts`. A job has a due time exactly when it is `RETRY_WAIT`. Attempt rows have unique `(job_id, attempt_number)` pairs and record claim time and optional completion results. Job and JobAttempt use generated UUIDs and name-based VARCHAR enums; Job stores JSON text in a String. [ADR 0002](decisions/0002-m3-execution-timing-and-history.md) owns the persistence decision.

Submission commits before the controller constructs the 202 response. See the [API contract](API.md) for submission and lookup.

## Claim transaction

When enabled, `JobWorker` uses fixed-delay scheduling and calls transactional `JobExecutionService.claimNext` once per poll. An empty result ends the poll. Claim captures one UTC time truncated to microseconds and passes it to native `JobRepository.findClaimCandidatesForUpdate` and the guarded JPQL update. Selection includes `QUEUED` jobs and `RETRY_WAIT` jobs with `next_attempt_at <= :now`. It orders by `created_at` for queued jobs or `next_attempt_at` for waiting jobs, then UUID, and uses `LIMIT 1 FOR UPDATE SKIP LOCKED` to select and lock at most one available candidate. The query casts `payload` from JSONB to text and aliases the returned columns as `id` and `payload` for `ClaimCandidateView`.

A conflicting row lock causes selection to skip that candidate and consider the next eligible row. If no eligible unlocked candidate is available, selection returns an empty list. Ordering applies to available candidates; it does not guarantee strict global FIFO or fairness. `SKIP LOCKED` skips conflicting row locks, but does not eliminate waits for table-level locks. [ADR 0004](decisions/0004-m4-skip-locked-claiming.md) records the PostgreSQL-specific choice.

The guarded update targets that UUID with the same eligibility rule. Success sets `RUNNING`, clears the due time, and uses `coalesce` to freeze the configured budget only when no budget is saved. The bulk update clears the persistence context, so the service reloads the job and saved budget. It derives the next one-based attempt number from the highest saved attempt number and inserts an open attempt with the captured claim time in the same transaction. Zero updated rows returns empty before attempt insertion. The immutable `ClaimedJob` carries job ID, payload, attempt ID, attempt number, and saved budget.

The SELECT's row lock remains held until the enclosing claim transaction commits or rolls back; flushing or clearing the persistence context does not release it. If attempt insertion fails, the claim update and attempted insertion roll back together and the lock is released. On success, the Spring transaction interceptor commits before returning the claim to `JobWorker`.

## Outbound HTTP

The claim proxy commits before the nontransactional `JobWorker` calls `WebhookClient.deliver`. A claim failure ends the poll before HTTP. Both service methods use default `REQUIRED` propagation and rely on the worker having no enclosing transaction. See [ADR 0003](decisions/0003-m2-execution-transaction-boundaries.md).

`WebhookProperties` is constructor-bound to an immutable record and requires an HTTP(S) URL with a host and positive timeouts. The receiver URL comes from operator configuration and can be outside loopback.

`WebhookClient` reuses a JDK `HttpClient` to POST the stored JSON as UTF-8 `application/json`. `JobWorker` passes `ClaimedJob.id()` to `deliver`, and the client uses it for `Idempotency-Key`. Each retry gets its own attempt ID and keeps the original job UUID. Redirect following is disabled. The client starts asynchronous I/O and waits for the result, so delivery is synchronous to the worker. The exchange deadline covers response-body consumption. Timeout or interruption cancels the exchange, and interruption restores the thread's interrupt flag.

A 2xx response produces `SUCCEEDED`. HTTP 408, 429, 500, 502, 503, and 504 produce `RETRYABLE_FAILURE`. Other HTTP responses produce `PERMANENT_FAILURE`. The client also classifies transport failures, including timeouts and connection refusal as retryable. `DeliveryResult` carries the outcome, optional HTTP status, and optional safe reason code. The client discards response bodies and logs no payloads, bodies, or exceptions.

Unexpected runtime exceptions escape `WebhookClient.deliver` rather than becoming receiver outcomes. `JobWorker` catches them at the delivery boundary, logs the job ID, attempt ID, attempt number, execution stage, and exception type, then ends the poll. It logs no payload, exception message, or stack trace. It does not call completion or schedule a retry: the committed job remains `RUNNING` with an open attempt, and the receiver may already have acted. Recovery of this state remains future work.

## Reference receiver

`WebhookController` validates the [webhook header](API.md#webhook-delivery) and passes its UUID to transactional `WebhookReceiptService.receiveOnce`. `WebhookReceiptRepository` inserts the receipt and, on a successful insert, increments `webhook_counter.effect_count` in the same transaction. A duplicate insert affects zero rows and returns without incrementing the counter. If the counter update does not affect exactly one row, the service throws and the transaction rolls back.

After the service returns, the controller logs the event UUID with `applied` or `already-present`. The optional demo delay runs after commit and applies only to `applied`, before HTTP 204. A concurrent duplicate can finish while the first HTTP response is still waiting. [ADR 0005](decisions/0005-receiver-idempotency.md) explains the conflict handling and scope of the guarantee.

## Completion transaction

Immediately after delivery returns, the worker samples the finish time from the UTC `Clock` and calls `JobExecutionService.complete` in a separate transaction. `RetryPolicy` uses the outcome, one-based attempt number, saved budget, and finish time. Success produces `SUCCEEDED`, including on the final allowed attempt. Permanent failure or exhausted retryable failure produces `FAILED`. A retryable failure with attempts remaining produces `RETRY_WAIT` and a due time calculated from the finish time using capped exponential backoff.

Completion first uses a guarded job `UPDATE` matching job UUID, `RUNNING` status, and the claim's attempt UUID against `current_attempt_id`. The statement writes the decision's status and optional due time while clearing `current_attempt_id` and `lease_expires_at` together. PostgreSQL acquires the job row lock for this update and holds it until the transaction ends. Zero updated rows returns `STALE` before any attempt write. Expiry alone does not reject completion: an expired lease makes the job eligible for the future recovery sweep, but completion may still apply while its attempt owns the job.

After one job row is updated, completion updates the exact open attempt, matching attempt ID, job ID, attempt number, and absent finish time and outcome. It records the finish time, outcome, optional HTTP status, and safe reason code. The direct JPQL updates flush and clear the persistence context; clearing it does not release PostgreSQL's row lock. An unexpected job update count, missing expected open attempt, or persistence error throws and rolls back both writes. Completion and future recovery use job-first ordering. If recovery clears or replaces ownership first, the old completion's guarded update affects zero rows.

Finish times, retry due times, and eligibility comparisons use microsecond precision. The worker logs applied completion after the completion proxy returns, a stale result separately, and a persistence failure with the exception type. Execution logs use safe job and attempt identifiers, attempt number, outcome, status, and due time. Neither a stale result nor a persistence failure replays HTTP. Recovery of an expired open attempt is a later task.

## Restart and failure limits

PostgreSQL retains committed `RETRY_WAIT` jobs, their due times and saved budgets, and their attempt history. After restart, an enabled worker uses the same eligibility rule at each poll. A retry still waits until its saved due time, and a successful claim assigns the next attempt number from the saved history. A due job waits for a poll to claim it.

A job interrupted after claim commits and before completion commits may stay `RUNNING` with an open attempt. The eligibility query skips `RUNNING` jobs, including after restart. A receiver may process a POST before a retryable error or timeout reaches the worker. A later attempt can deliver the same payload again, so the receiver may observe duplicate delivery.

Each worker performs one synchronous delivery at a time. Receiver idempotency protects the reference receiver's transactional effect when another delivery occurs. Recovery of a stranded job remains a separate decision tracked in [CURRENT.md](../CURRENT.md#limitations-and-next-decision). [ADR 0001](decisions/0001-postgresql-as-queue.md) records the storage choice.
