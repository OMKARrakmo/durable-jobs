# Current state

**Stage** Foundation prepared for developer review. Milestone 1 awaits explicit approval.

## Present in the checkout

The Java 21 / Spring Boot 4.2.0 application connects to locally installed PostgreSQL through environment-backed settings. Flyway owns migrations and Hibernate validates mappings. The schema and detailed API contracts are pending. The optional startup test uses a separate local test database.

## Verification

On 10 December 2026, `.\mvnw.cmd -B clean test-compile` returned BUILD SUCCESS for the revised application and test sources on Java 21. Application startup, the database startup test, milestone acceptance checks and developer ownership checks await verification.

## Next small task

Review the foundation and run the commands in [README.md](README.md) from the IntelliJ terminal. Observe the wrapper JDK, package result, database connection, and startup logs. After explicit approval to start M1, settle the submission payload, response, validation rules, and minimum schema before writing a migration or entity.
