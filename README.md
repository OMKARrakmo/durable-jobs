# Durable Jobs

A Spring Boot learning project for durable webhook delivery. The goal is to submit a job, follow its state across restarts, and explain how retries and competing workers behave. M1 submission and lookup are implemented, with all M1 functional acceptance checks complete based on developer reports, including failed-commit verification confirmed on 15 December 2026. Automated test results and learning evidence are tracked separately. [Current state and next task](CURRENT.md)

## Run locally

Open pom.xml in IntelliJ as a Maven project and select JDK 21. Run the following from the project root in PowerShell.

1. Review the test database requirements below before building with `.\mvnw.cmd clean package`. This produces a JAR under target/. Database tests are opt-in.
2. Start your locally installed PostgreSQL server. In psql as a PostgreSQL administrator, run the following once. The password prompt keeps the role password out of SQL history.

```sql
CREATE ROLE durable_jobs_local LOGIN;
\password durable_jobs_local
CREATE DATABASE durable_jobs OWNER durable_jobs_local;
```

3. Set DB_PASSWORD in the launching environment or IDE, and configure DB_URL and DB_USER for your local database/role. The .env import in application.properties is currently commented out, so creating .env alone does not configure the app.
4. Run `.\mvnw.cmd spring-boot:run`. The HTTP listener binds to 127.0.0.1:8080. See [API contract](docs/API.md) for POST submission and GET lookup.

### Database tests

Use a separate database named durable_jobs_test on localhost:5432 owned by a local test role. In your terminal environment, set TEST_DB_USER and TEST_DB_PASSWORD to that role's credentials. Set `$env:RUN_DB_TESTS = 'true'`, then run `.\mvnw.cmd test`. Expect two passing tests: application context and repository persistence. With the flag unset both tests are skipped.

Both database tests explicitly select durable_jobs_test and require TEST_DB_USER and TEST_DB_PASSWORD, with no fallback to DB_URL, DB_USER, or DB_PASSWORD. Flyway uses the test datasource. Each test asserts PostgreSQL's current_database() is durable_jobs_test. The repository test rolls back test data; Flyway migrations are not rolled back. Skipped tests are not passing tests. Normal application configuration still defaults to durable_jobs (subject to DB_URL overrides).

## Repository map

- [CURRENT.md](CURRENT.md) records verified work and the next small task.
- [AGENTS.md](AGENTS.md) defines the IntelliJ and Codex CLI working agreement.
- [Roadmap](docs/ROADMAP.md) defines four v1 milestones and their acceptance checks.
- [Architecture](docs/ARCHITECTURE.md) describes package ownership, transaction boundaries, and limitations.
- [API contract](docs/API.md) describes the implemented HTTP surface, validation limits, and error responses.
- [Architecture decisions](docs/decisions/0001-postgresql-as-queue.md) record choices and trade-offs. Older material in docs/archive is historical.
