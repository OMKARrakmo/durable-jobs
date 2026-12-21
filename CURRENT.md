# Current project status

## M1: durable submission

Accepted. The developer verified durable submission and lookup across restart, validation rejection without insertion, and failed submission commit without a 202 response. See the [API contract](docs/API.md).

## M2: execute one webhook

Implemented. The developer verified HTTP 204 success and HTTP, connection, and timeout failures against a local receiver. Claim commits before delivery; completion uses a separate transaction. See [architecture](docs/ARCHITECTURE.md).

## M3: retries and attempt history

Accepted for one worker based on developer verification.

### Developer verification

- Claim committed `RUNNING`, budget 3, and one open attempt before HTTP. A retry due after captured claim time was excluded; equality was eligible and preserved its saved budget of 2. A rejected claim created no attempt.
- An invalid attempt insert rolled back the claim update. A deliberate completion fault rolled back both completion writes, leaving `RUNNING` and an open attempt. Temporary application faults were removed.
- HTTP 503 scheduled a retry with a finished attempt. The developer confirmed 503 -> 503 -> 204 across restart, three attempts ending in `SUCCEEDED`, and persistent retryable failure ending in `FAILED` at the saved cap.

### Developer ownership

M3 supplies isolated fault-debugging evidence. The focused modification/end-to-end run, flow explanation, three failure cases, and test understanding remain open. See the [ownership exercise](docs/ROADMAP.md#developer-ownership-exercise-during-m4).

## M4: concurrent workers

Task 2 is implemented and its focused PostgreSQL check passed. Developer diff review remains pending. The selected strategy is recorded in [ADR 0004](docs/decisions/0004-m4-skip-locked-claiming.md).

### Developer verification: Task 1

With two independent JVMs at READ COMMITTED, the developer captured PostgreSQL evidence that B blocked behind A on the same job. A updated one row; B updated zero and returned without delivery. One committed attempt and one receiver POST ended in `SUCCEEDED` with HTTP 204.

### Developer verification: Task 2

The developer reported compile success. In IntelliJ and the separate PostgreSQL database `durable_jobs_claim_check`, A held J1's selection lock while B committed J2 before HTTP. The observer saw J1 `QUEUED` with no attempts and J2 `RUNNING` with budget 3 and one open attempt numbered 1. A `FOR UPDATE NOWAIT` probe confirmed J1 remained locked. M3 rollback evidence is reused.

### Limitations and why

- Task 3 still needs the full one-job repeat, capacity during HTTP, and due-retry timing/numbering checks through the native selection; Task 2 verified only the focused J1/J2 claim behavior.
- A crash can strand `RUNNING` jobs; retries can duplicate external effects; throughput and fairness remain unmeasured. Recovery, idempotency, and measurement belong to [later milestones](docs/ROADMAP.md#later-milestones), outside M4 acceptance.

### Next decision

Review the Task 2 diff, then proceed to Task 3. Commits remain the developer's decision.
