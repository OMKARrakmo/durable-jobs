# M1 API

Implemented; all M1 functional acceptance checks are complete based on developer reports. The developer reported the functional checks working on 14 December 2026 and confirmed the remaining failed-commit check on 15 December. Detailed test outputs were not supplied; see [CURRENT.md](../CURRENT.md) for evidence and separate automated-test and learning records.

POST `/api/jobs` with `Content-Type: application/json`:

```json
{"payload":{"event":"order.created","orderId":"123"}}
```

`payload` must be a JSON object. Empty objects and nested JSON values are allowed. Missing, null, scalar, or array payloads are rejected. The compact serialized payload alone must be at most 65,536 UTF-8 bytes (inclusive).

On success, return **202**, `Location: /api/jobs/{id}`, and:

```json
{"id":"<generated UUID>","status":"QUEUED","payload":{"event":"order.created","orderId":"123"},"createdAt":"<UTC timestamp>"}
```

The application sets createdAt at microsecond precision. JPA generates the UUID. The public transactional service method saves the job and maps the saved entity; Spring commits before returning to the controller, which then constructs 202. Commit failure propagates to the generic error handler.

GET `/api/jobs/{id}` returns **200** with the same four fields from persistence. JSON object field order is not guaranteed. UUIDs must use the canonical hyphenated form (case insensitive).

Errors contain only numeric `status` and a safe `message`:

| Status | Message | Condition |
|---|---|---|
| 400 | Invalid request | Invalid payload, malformed JSON, or malformed UUID |
| 404 | Job not found: <UUID> | Valid UUID with no matching row; requested UUID is shown in canonical lowercase form |
| 500 | Internal server error | Unexpected errors, including failed commit |

No database exception details or raw payloads are included in these error responses. The developer reports the discussed payload boundary checks working, without supplying individual byte measurements. On 15 December 2026, the developer explicitly confirmed that a failed commit returned a generic 500, no 202/Location, and left no persisted job. This is developer-reported verification; no agent runtime check or captured logs accompany it.
