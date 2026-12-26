# Job and webhook API

The caller contract covers `POST /api/jobs`, `GET /api/jobs/{id}`, and `GET /api/jobs/{id}/attempts`. See [README](../README.md#run-locally) for listener and worker settings and [CURRENT.md](../CURRENT.md) for acceptance evidence.

## Submission

POST `/api/jobs` with `Content-Type: application/json`:

```json
{"payload":{"event":"order.created","orderId":"123"}}
```

The payload must be a JSON object; empty objects and nested values are allowed. Missing, null, scalar, and array payloads are rejected. The compact serialized payload alone is limited to 65,536 UTF-8 bytes inclusive.

Success returns **202**, `Location: /api/jobs/{id}`, and:

```json
{"id":"<generated UUID>","status":"QUEUED","payload":{"event":"order.created","orderId":"123"},"createdAt":"<UTC timestamp>"}
```

JPA generates the UUID; the application sets createdAt at microsecond precision. The submission transaction commits before the controller builds 202. Acceptance acknowledges persistence, not successful delivery. With the worker enabled, the stored state may advance before the caller performs a GET.

Each accepted submission creates a new job UUID, including repeated submissions of identical JSON.

## Lookup and execution

GET `/api/jobs/{id}` returns **200** with the same four fields from persistence. `status` can be `QUEUED`, `RUNNING`, `RETRY_WAIT`, `SUCCEEDED`, or `FAILED`. UUID input must use canonical hyphenated form, case insensitive. JSON object field order can vary.

`RETRY_WAIT` means an attempt had a retryable delivery outcome or was abandoned by recovery, and the job has attempts remaining. The same UUID becomes eligible at its saved due time and can stay in `RETRY_WAIT` until an enabled worker polls and claims it. Lookup continues to return 200. `createdAt` remains the submission time. The response exposes the current status and omits the retry due time, execution timestamps, attempt budget, and [attempt history](#attempt-history). `SUCCEEDED` and `FAILED` are terminal states.

Lease recovery can also schedule `RETRY_WAIT` after an abandoned execution when saved budget remains. An abandoned final execution produces `FAILED` even when the receiver may already have acted. Sender state does not reconcile receiver state. Recovery implementation status is recorded in [CURRENT.md](../CURRENT.md#worker-crash-recovery-task-3).

The scheduled worker handles delivery. [Architecture](ARCHITECTURE.md) describes execution and failure behavior.

## Attempt history

GET `/api/jobs/{id}/attempts` returns **200** with the job's current `status`, its saved `maxAttempts`, and an `attempts` array ordered by `attemptNumber` ascending. UUID validation follows the job lookup contract. An unknown job returns 404.

```json
{
  "jobId": "d4955428-84bc-4bc4-858f-e028524c764b",
  "status": "SUCCEEDED",
  "maxAttempts": 3,
  "attempts": [
    {
      "id": "a1e6c0d2-5fd4-4c97-8e35-2f4b1d6f3c11",
      "attemptNumber": 1,
      "claimedAt": "2026-12-26T10:00:02Z",
      "finishedAt": "2026-12-26T10:00:03Z",
      "outcome": "SUCCEEDED",
      "httpStatus": 204,
      "reasonCode": null
    }
  ]
}
```

`jobId` repeats the requested job UUID, and `status` is the job's status at read time. `maxAttempts` is the saved attempt limit; it is null until the first claim saves it. An existing job with no attempts returns `"attempts": []`.

Each attempt `id` identifies that attempt. `claimedAt` and `finishedAt` are UTC timestamps. Outcomes are `SUCCEEDED`, `RETRYABLE_FAILURE`, `PERMANENT_FAILURE`, and `ABANDONED`. An open attempt has null `finishedAt`, `outcome`, `httpStatus`, and `reasonCode`. An abandoned attempt has null `httpStatus` and reason `LEASE_EXPIRED`. Other failures may also have a null HTTP status when no response was recorded.

The endpoint reads the job and its committed history in a read-only service transaction. Workers may add or finish attempts between requests. The response contains the persisted attempt fields, including optional safe reason codes. Historical retry due times are outside this response.

For a job UUID returned by submission, run the following from PowerShell and expect the wrapper with its attempt array. A freshly submitted job with the worker disabled returns `"attempts": []` and `maxAttempts` null.

```powershell
curl.exe -i "http://127.0.0.1:8080/api/jobs/<job-uuid>/attempts"
```

## Webhook delivery

The sender POSTs the stored JSON payload as `application/json` to its configured receiver URL. `Idempotency-Key` carries the job UUID as a hyphenated string and stays the same on every attempt of that job.

The local reference receiver accepts `POST /webhook` on `127.0.0.1:8081`. It accepts a canonical hyphenated UUID in either case. It returns `204 No Content` after the first effect commits or when the receipt already exists. A missing or malformed key gets `400 Bad Request` with `{"status":400,"message":"Invalid request"}`. The reference receiver uses the key alone to identify duplicates; see [ADR 0005](decisions/0005-receiver-idempotency.md). Repeat deliveries can also follow worker crash recovery; see [ADR 0006](decisions/0006-bounded-worker-crash-recovery.md).

## Errors

Error bodies contain numeric status and a safe message:

| Status | Message | Condition |
|---|---|---|
| 400 | Invalid request | Invalid payload, malformed JSON, or malformed UUID |
| 404 | `Job not found: <UUID>` | No row for a valid UUID; ID is shown in canonical lowercase |
| 405 | Method not allowed | Unsupported HTTP method for a mapped endpoint; `Allow` lists supported methods |
| 500 | Internal server error | Unexpected error, including failed submission commit |

`GlobalExceptionHandler` explicitly maps `ValidationException`, unreadable request bodies, and argument type mismatches to 400. This includes the entire `ValidationException` hierarchy. The controller and service's existing `ResponseStatusException` input rejections also map to 400. `JobNotFoundException` maps to 404. `HttpRequestMethodNotSupportedException` maps to 405 with a safe error body and an `Allow` header listing supported methods; the developer manually verified this response. Other exceptions handled by the advice map to 500.

The advice does not preserve Spring MVC's status codes and headers for unlisted framework errors. Unsupported content types and missing-route exceptions can therefore reach the generic 500 handler. A client that rejects JSON may receive an error response without the JSON body.

Error responses omit raw payloads and database exception details. `GET /api/jobs/{id}/attempts` applies the same `400` (malformed UUID) and `404` (unknown job) rules as `GET /api/jobs/{id}`. Worker delivery outcomes update the job independently of the submission response. See [restart and failure limits](ARCHITECTURE.md#restart-and-failure-limits).

## Related decisions

- [0001 Use PostgreSQL as the job queue](decisions/0001-postgresql-as-queue.md) — durable job storage and single-commit submission.
- [0002 M3 execution timing and history](decisions/0002-m3-execution-timing-and-history.md) — retry scheduling, saved budget, and attempt history fields.
- [0003 M2 execution transaction boundaries](decisions/0003-m2-execution-transaction-boundaries.md) — claim commit before HTTP and ownership-checked completion.
- [0004 M4 PostgreSQL SKIP LOCKED claiming](decisions/0004-m4-skip-locked-claiming.md) — concurrent candidate selection across workers.
- [0005 Receiver idempotency by job UUID](decisions/0005-receiver-idempotency.md) — `Idempotency-Key` header and reference receiver deduplication.
- [0006 Bounded worker crash recovery](decisions/0006-bounded-worker-crash-recovery.md) — lease expiry, `ABANDONED` attempts, and recovery transitions.
