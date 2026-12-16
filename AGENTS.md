# Working on Durable Jobs

## Start each session

Read CURRENT.md, pom.xml, and the relevant active document in docs/. Use README.md for local setup and docs/ROADMAP.md for milestone boundaries. Treat docs/archive as historical material. The developer's latest instructions take precedence. Keep proposed design, implemented code, observed behavior, and demonstrated understanding distinct.

## Work with the developer

Work one approved milestone and one manageable task at a time. Milestone 1 requires explicit approval after foundation review. Explain significant choices and trade-offs before editing. Begin each slice with observable behavior. Respect code the developer chooses to write. Keep read-only requests read-only.

The developer uses Codex CLI in the IntelliJ terminal and runs local PostgreSQL, Maven, the app, Postman, and SQL checks personally. Provide commands and expected observations. Let the developer inspect Git diffs and decide on commits. Retain actual observations for the milestone handoff and leave unknowns pending.

## Documentation and handoff

After each task, give a brief chat summary of what changed, what was verified, and what is pending. Update repository documentation once at the end of each milestone. Keep CURRENT.md as a short handoff covering current behavior, observed evidence and open checks, limitations, and the next milestone. Update README, API, architecture, and roadmap only where their content changed. Write an ADR for a meaningful architectural decision. Keep each fact in one place and link to it.

## Engineering conventions

Use Java 21, Spring Boot, Spring Data JPA, PostgreSQL, and Flyway. Keep credentials in environment variables or ignored local configuration. Keep local HTTP listeners on loopback. Log safe identifiers and outcomes. Use feature packages and constructor injection. Add classes only when an approved use case needs them.

Use versioned Flyway migrations for approved schema changes. Hibernate validates mappings. Keep database transactions short, commit before acknowledging submission, and perform external HTTP outside transactions. Document claim and retry guarantees only after testing them against PostgreSQL. Use a separate database for experiments and integration tests.

## Keep implementation simple

Prefer the simplest implementation that correctly satisfies the current milestone. Do not introduce defensive programming, abstractions, lifecycle management, concurrency mechanisms, or additional classes unless they solve a concrete requirement.

Before adding complexity, explain:

1. What problem it solves.
2. Whether it is necessary for the current milestone.
3. What simpler alternative exists.

Prioritize readable, maintainable, idiomatic Java and Spring Boot code that the developer can understand and explain in an interview. Avoid speculative future-proofing and unnecessarily clever or compact code. Use common Java features when they improve readability. Preserve existing behavior when improving code. Keep explanations and status updates concise.

## Review and learning

Keep testing minimal and proportional to the current task. Check the necessary success path and relevant failure cases with the smallest useful set of steps. Do not turn routine verification into an exhaustive checklist or repeat passing checks without a concrete reason. Add checks only when milestone acceptance, a changed behavior, or an observed failure requires them. Keep developer-reported results separate from agent-executed checks.

In the task's chat handoff, explain the flow and changed files, supply minimal verification steps and relevant failure cases, and state limitations. Before marking a feature ready to merge, retain evidence that the developer explained the flow and key classes, identified three failures, understood its tests, made a small modification, and debugged a deliberately introduced fault in an isolated branch or worktree. Keep intentional faults opt-in. Ask one question at a time during requested tutoring. Treat tests and developer understanding as separate evidence.
