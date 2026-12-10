# Working on Durable Jobs

## Start each session

Read CURRENT.md, pom.xml, and the relevant active document in docs/. Use README.md for local setup and docs/ROADMAP.md for milestone boundaries. Treat docs/archive as historical material. The developer's latest instructions take precedence. Keep proposed design, implemented code, observed behavior, and demonstrated understanding distinct.

## Work with the developer

Work one approved milestone and one manageable task at a time. Milestone 1 requires explicit approval after foundation review. Explain significant choices and trade-offs before editing. Begin each slice with observable behavior. Respect code the developer chooses to write. Keep read-only requests read-only.

The developer uses Codex CLI in the IntelliJ terminal and runs local PostgreSQL, Maven, the app, Postman, and SQL checks personally. Provide commands and expected observations. Let the developer inspect Git diffs and decide on commits. Record actual observations in CURRENT.md and leave unknowns pending.

## Engineering conventions

Use Java 21, Spring Boot, Spring Data JPA, PostgreSQL, and Flyway. Keep credentials in environment variables or ignored local configuration. Keep local HTTP listeners on loopback. Log safe identifiers and outcomes. Use feature packages and constructor injection. Add classes only when an approved use case needs them.

Use versioned Flyway migrations for approved schema changes. Hibernate validates mappings. Keep database transactions short, commit before acknowledging submission, and perform external HTTP outside transactions. Document claim and retry guarantees only after testing them against PostgreSQL. Use a separate database for experiments and integration tests.

## Review and learning

After a slice, explain the flow and changed files, supply verification steps and failure cases, and record limitations. Before marking a feature ready to merge, retain evidence that the developer explained the flow and key classes, identified three failures, understood its tests, made a small modification, and debugged a deliberately introduced fault in an isolated branch or worktree. Keep intentional faults opt-in. Ask one question at a time during requested tutoring. Treat tests and developer understanding as separate evidence.
