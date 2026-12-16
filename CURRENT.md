# M2 closeout

M1 and M2 implementation are closed out. M1 functional acceptance is developer-reported complete; the developer reports the M2 worker works as intended. This handoff records evidence separately from source inspection, automated tests, and learning evidence.

## Current behavior

The shipped API supports durable submission and UUID lookup. The opt-in worker performs one claim, synchronous webhook delivery, and separate completion per poll. See [API](docs/API.md), [architecture](docs/ARCHITECTURE.md), and [shipped settings](README.md#shipped-settings). The transaction decision is recorded in [ADR 0003](docs/decisions/0003-m2-execution-transaction-boundaries.md).

## Observed evidence

All runtime observations below are developer-reported; individual request/SQL output, logs, and debugger captures were not supplied.

- **M1 accepted:** foundation reviewed and M1 explicitly approved; V1/schema checks, build/startup, POST 202 and Location, matching persisted fields, lookup after restart, invalid-input rejection without insertion, empty/nested payload acceptance, payload byte boundaries, existing/missing/malformed UUID behavior. The developer separately confirmed failed submission commit returns generic 500, no 202/Location, and no persisted job.
- **M2 persistence:** Flyway V2 applied in PostgreSQL and preserved an existing QUEUED row.
- **M2 client:** compilation with tests skipped was reported successful. HTTP 204 succeeded; HTTP 500/503, connection refusal, and a response delayed beyond the timeout failed. The earlier scratch used a 3-second delay against a roughly 2-second deadline; that historical check does not establish the current shipped timeout values.
- **M2 worker:** the developer reports checking the scheduled flow and that it works as intended. Do not expand this general report into specific SQL/debugger or persistence-failure results.
- **Documentation closeout:** the agent cross-checked settings, API, migrations, claim/client/worker flow, and test configuration against the checked-in source. Documentation diff/links checked; no Maven, application, HTTP, SQL, or database execution performed for this closeout.

## Open evidence and limitations

Individual committed-claim visibility, HTTP-outside-transaction debugger observations, Java claim/completion edge cases, failed claim commit, completion exception/zero-row/no-replay results, and Spring property-binding observations remain unrecorded where not supplied. Current automated test pass/skip counts and results are unrecorded; compilation with tests skipped is not test evidence. The existing tests cover context/database identity and repository persistence, not the integrated worker.

Learning evidence required by [AGENTS.md](AGENTS.md) remains incomplete: flow/class explanation, three failures, test understanding, modification, and isolated opt-in fault debugging are not all recorded. The earlier UUID mapping modification is recorded; merge readiness is not inferred from functional reports.

There are no retries, attempt history, execution timestamps, lease recovery, idempotency, or demonstrated multi-process concurrency guarantees. A crash or failed completion can leave RUNNING stuck; a timeout or failed outcome commit cannot prove the receiver performed no action. No exactly-once guarantee is made.

## Next milestone

M3 starts with one design decision: retryable outcomes, attempt history, backoff, and the total attempt cap, including atomic recording of an attempt outcome and next job state. [Timing/history ADR 0002](docs/decisions/0002-m3-execution-timing-and-history.md) remains Proposed. No M3 schema, implementation, or additional task is authorized by this closeout.
