# Durable Jobs

A Java 21 / Spring Boot project for durable webhook delivery. It implements submission, lookup, and one synchronous scheduled worker per application process, with retry scheduling and attempt history. Independent processes share PostgreSQL for claiming work. See [CURRENT.md](CURRENT.md) for verified outcomes, operational limits, and the next decision.

## Run locally

Open pom.xml in IntelliJ as a Maven project with JDK 21. Use locally installed PostgreSQL. In psql as an administrator, create the development database/role once:

```sql
CREATE ROLE durable_jobs_local LOGIN;
\password durable_jobs_local
CREATE DATABASE durable_jobs OWNER durable_jobs_local;
```

In the launching environment or IntelliJ run configuration, set `DB_USER=durable_jobs_local` and set `DB_PASSWORD` to the password you chose for that role. Both are required. Set `DB_URL` if your database address differs from the default below. The [.env.example](.env.example) selects the role above. The application does not automatically load .env files, so creating .env alone does not configure the app.

From the project root in PowerShell, run `.\mvnw.cmd -DskipTests compile` and look for `BUILD SUCCESS`. The worker is disabled by default. For a submission and lookup check, start the app with the worker explicitly disabled.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--durable-jobs.worker.enabled=false"
```

In IntelliJ, put `--durable-jobs.worker.enabled=false` in Program arguments for the same setup. The app listens on `127.0.0.1:8080`. A [valid submission](docs/API.md#submission) returns `202` with a `Location` header. With the worker disabled, a GET to that location returns the same job in `QUEUED`.

### Run the local reference receiver

Create its separate database in psql as an administrator. The example reuses the development role created above.

```sql
CREATE DATABASE durable_jobs_receiver OWNER durable_jobs_local;
```

In a separate PowerShell terminal, set `RECEIVER_DB_PASSWORD` to the development role's password in the environment. From the project root, run:

```powershell
$env:RECEIVER_DB_URL = 'jdbc:postgresql://localhost:5432/durable_jobs_receiver'
$env:RECEIVER_DB_USER = 'durable_jobs_local'
.\mvnw.cmd -f tools/reference-receiver/pom.xml spring-boot:run
```

Wait for the receiver to listen on `127.0.0.1:8081`. In the sender terminal, restart the app with the worker enabled.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--durable-jobs.worker.enabled=true --durable-jobs.worker.poll-delay=2s"
```

Submit a job and look for its UUID with `effect=applied` in the receiver log. Look up the job and expect `SUCCEEDED`. See the [webhook contract](docs/API.md#webhook-delivery).

The receiver's `reference-receiver.demo.response-delay` defaults to `0s`. To reproduce an exchange timeout after the receiver commits, restart the receiver with a `20s` delay. The sender's default exchange timeout is `6s`.

```powershell
.\mvnw.cmd -f tools/reference-receiver/pom.xml spring-boot:run "-Dspring-boot.run.arguments=--reference-receiver.demo.response-delay=20s"
```

## Shipped settings

These values are from [application.properties](src/main/resources/application.properties). The startup commands above override the worker settings for that run.

| Setting | Shipped value |
|---|---|
| HTTP listener | 127.0.0.1:8080 |
| DB_URL fallback | jdbc:postgresql://localhost:5432/durable_jobs |
| DB_USER | Required; no default |
| DB_PASSWORD | Required; no default |
| durable-jobs.webhook.receiver-url | http://127.0.0.1:8081/webhook |
| durable-jobs.webhook.connect-timeout | 3s |
| durable-jobs.webhook.exchange-timeout | 6s |
| durable-jobs.worker.enabled | false |
| durable-jobs.worker.poll-delay | 10s fixed delay after each poll finishes |
| durable-jobs.retry.max-attempts | 3 total attempts, saved on first claim |
| durable-jobs.retry.initial-delay | 5s |
| durable-jobs.retry.max-delay | 60s |

Each process executes at most one delivery attempt per poll, then waits ten seconds before polling again. Under continuous backlog, this allows approximately six attempts per minute per process when processing time is negligible; slower deliveries reduce that rate. Retry attempts also use this capacity. This is a consequence of the configuration, not a measured throughput result.

The exchange timeout bounds the exchange, including connection time and response-body consumption. Flyway is enabled, Hibernate validates mappings, and open-in-view is disabled. SQL printing is disabled. Hibernate and PostgreSQL logging use `WARN`; Spring ORM/JPA and transaction logging use `INFO`.

## Database tests

Use a separate database named durable_jobs_test on localhost:5432. Both existing tests require TEST_DB_USER/TEST_DB_PASSWORD and `RUN_DB_TESTS=true`, explicitly select that database, and assert its identity. They have no development-credential fallback.

Run `.\mvnw.cmd test` with the flag unset to skip both database tests, or set the flag and test credentials to execute the two tests. They cover application context/database identity and repository persistence. The repository test rolls back its data; Flyway migrations are not rolled back.

## Documentation

- [Working agreement](AGENTS.md)
- [API](docs/API.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [Storage decision](docs/decisions/0001-postgresql-as-queue.md)
- [M2 transaction decision](docs/decisions/0003-m2-execution-transaction-boundaries.md)
- [M3 timing/history decision](docs/decisions/0002-m3-execution-timing-and-history.md)
- [Receiver idempotency decision](docs/decisions/0005-receiver-idempotency.md)
