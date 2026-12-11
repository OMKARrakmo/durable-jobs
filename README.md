# Durable Jobs

A Spring Boot learning project for durable webhook delivery. The goal is to submit a job, follow its state across restarts, and explain how retries and competing workers behave. The repository currently contains the application foundation. [Current state and next task](CURRENT.md)

## Run the foundation locally

Open pom.xml in IntelliJ as a Maven project and select JDK 21. Run the following from the project root in PowerShell.

1. Build with `.\mvnw.cmd clean package`. This produces a JAR under target/. The database startup test is opt-in.
2. Start your locally installed PostgreSQL server. In psql as a PostgreSQL administrator, run the following once. The password prompt keeps the role password out of SQL history.

```sql
CREATE ROLE durable_jobs_local LOGIN;
\password durable_jobs_local
CREATE DATABASE durable_jobs OWNER durable_jobs_local;
```

3. Run `Copy-Item .env.example .env` and set DB_PASSWORD in .env to the password you chose. Adjust DB_URL and DB_USER if your local settings differ.
4. Run `.\mvnw.cmd spring-boot:run`.  

### Optional database startup test

Create a separate database named durable_jobs_test on localhost:5432 owned by a local test role. In your terminal environment, set TEST_DB_USER and TEST_DB_PASSWORD to that role's credentials. Set `$env:RUN_DB_TESTS = 'true'`, then run `.\mvnw.cmd test`. Expect one passing application-context test. With the flag unset the test is skipped.

## Repository map

- [CURRENT.md](CURRENT.md) records verified work and the next small task.
- [AGENTS.md](AGENTS.md) defines the IntelliJ and Codex CLI working agreement.
- [Roadmap](docs/ROADMAP.md) defines four v1 milestones and their acceptance checks.
- [Architecture](docs/ARCHITECTURE.md) describes package ownership, transaction boundaries, and limitations.
- [API planning](docs/API.md) tracks the intended HTTP surface and open contract decisions.
- [Architecture decisions](docs/decisions/0001-postgresql-as-queue.md) record choices and trade-offs. Older material in docs/archive is historical.


