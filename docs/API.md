# Job API

Submission and lookup keep the same request and response shape through M3. See [CURRENT.md](../CURRENT.md) for acceptance evidence and [README](../README.md#shipped-settings) for listener and worker settings.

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

## Lookup and execution

GET `/api/jobs/{id}` returns **200** with the same four fields from persistence. `status` can be `QUEUED`, `RUNNING`, `RETRY_WAIT`, `SUCCEEDED`, or `FAILED`. UUID input must use canonical hyphenated form, case insensitive. JSON object field order can vary.

`RETRY_WAIT` means the last delivery attempt failed with a retryable outcome and the job has attempts remaining. The same UUID becomes eligible at its saved due time and can stay in `RETRY_WAIT` until an enabled worker polls and claims it. Lookup continues to return 200. `createdAt` remains the submission time. The response exposes the current status and omits the retry due time, execution timestamps, attempt budget, and attempt history. `SUCCEEDED` and `FAILED` are terminal states.

There is no execution/debug endpoint. The scheduled worker delivers the stored payload object itself, without the job response envelope. [Architecture](ARCHITECTURE.md) describes execution and failure behavior.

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

Error responses omit raw payloads and database exception details. Worker delivery outcomes update the job independently of the submission response. See [restart and failure limits](ARCHITECTURE.md#restart-and-failure-limits).
