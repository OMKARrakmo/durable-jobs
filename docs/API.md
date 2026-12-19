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

GET `/api/jobs/{id}` returns **200** with the same four fields from persistence. Status can be QUEUED, RUNNING, RETRY_WAIT, SUCCEEDED, or FAILED. `RETRY_WAIT` means a retry has been scheduled and awaits a poll at or after its due time. createdAt remains submission time; the API has no execution timestamps, due time, attempt budget, or attempt history. JSON object field order is not guaranteed. UUID input must have canonical hyphenated form, case insensitive.

There is no execution/debug endpoint. The scheduled worker delivers the stored payload object itself, without the job response envelope. [Architecture](ARCHITECTURE.md) describes execution and failure behavior.

## Errors

Error bodies contain numeric status and a safe message:

| Status | Message | Condition |
|---|---|---|
| 400 | Invalid request | Invalid payload, malformed JSON, or malformed UUID |
| 404 | `Job not found: <UUID>` | No row for a valid UUID; ID is shown in canonical lowercase |
| 500 | Internal server error | Unexpected error, including failed submission commit |

These error responses contain no raw payload or database exception details. The worker attempts to persist delivery outcomes independently of submission; they do not change a previously returned submission response. Persistence-failure limits are described in [architecture](ARCHITECTURE.md#limits-and-next-design).
