# Working on Durable Jobs

## Start each session

Read CURRENT.md, pom.xml, and the relevant active document in docs/. Use README.md for local setup and docs/ROADMAP.md for milestone boundaries. Treat docs/archive as historical material. The developer's latest instructions take precedence. Keep proposed design, implemented code, observed behavior, and demonstrated understanding distinct.

## Work with the developer

Work one approved milestone and one manageable task at a time. Milestone 1 requires explicit approval after foundation review. Explain significant choices and trade-offs before editing. Begin each slice with observable behavior. Respect code the developer chooses to write. Keep read-only requests read-only.

The developer uses Codex CLI in the IntelliJ terminal and runs local PostgreSQL, Maven, the app, Postman, and SQL checks personally. Let the developer inspect Git diffs and decide on commits.

## Writing project documentation

Write for a backend engineer opening the repository for the first time. Lead with what they need to know or do. Use plain language and the actual names of classes, settings, endpoints, and job states. Explain a choice when it affects behavior or a future decision.

Give each document one purpose.

- README.md explains what the project does, its prerequisites, how to run it, and what a successful first run looks like.
- CURRENT.md summarizes completed work, verified outcomes, operational limits, and the next decision. Replace superseded status at closeout.
- docs/API.md defines the caller's contract through requests, responses, validation rules, status codes, and meaningful examples.
- docs/ARCHITECTURE.md traces a job through the components that own each step, including transaction boundaries and failure behavior.
- docs/ROADMAP.md tracks milestone scope, acceptance criteria, and progress.
- Write one ADR per meaningful decision. Record its context, options, rationale, consequences, and status. Mark proposals as Proposed until approved.

Put steps in execution order. State prerequisites where needed and pair each command with the observation that shows it worked. Check examples, defaults, and links against the implementation.

Record the verification method and outcome once. Developer-performed manual checks count as verification. Attribute them to the developer and distinguish them from agent-executed checks. Claim an automated test result only when that test was run. Carry an open check forward only if it affects acceptance or the developer requests it.

Describe operational consequences, such as a job remaining RUNNING after a crash. Link to the document that owns a fact. Omit chat transcripts, task diaries, repeated disclaimers, and inventories of checks the agent did not run. Use tables, diagrams, or code examples only when they clarify the subject.

After each task, give a short chat handoff covering the changed files and flow, verification, relevant limitations, and pending work. Include minimal verification steps and relevant failure cases when needed. At milestone closeout, update only documents whose content changed. Read the final diff for stale instructions, contradictions, and repetition.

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

Keep testing minimal and proportional to the current task. Check the necessary success path and relevant failure cases with the smallest useful set of steps. Do not turn routine verification into an exhaustive checklist or repeat passing checks without a concrete reason. Add checks only when milestone acceptance, a changed behavior, or an observed failure requires them.

Before marking a feature ready to merge, retain evidence that the developer explained the flow and key classes, identified three failures, understood its tests, made a small modification, and debugged a deliberately introduced fault in an isolated branch or worktree. Keep intentional faults opt-in. Treat tests and developer understanding as separate evidence.

Run a short questioning session at every milestone closeout and at natural task boundaries after substantial design decisions or implementation work. Work in small chunks: ask one question, wait for the developer's answer, then continue. Choose questions about the actual flow, key classes, decision rationale and alternatives, transaction boundaries, tests, failure cases, and limits of the guarantees. Reuse prior evidence rather than repeating topics already demonstrated.

Let the developer explain first. Correct misconceptions briefly and use a focused follow-up to check understanding. Use compact ASCII diagrams when helpful and include the class name and current line number for debugger breakpoints. Record demonstrated understanding and remaining gaps in CURRENT.md, separately from functional acceptance. If the developer pauses or skips the review, keep gaps pending. Do not turn the review into a new implementation or deliberate-fault exercise without explicit agreement.
