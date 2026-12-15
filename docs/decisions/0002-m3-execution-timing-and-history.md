# 0002 M3 execution timing and history

**Status** Proposed for M3 design review; no schema or implementation approved by this record.

**Context** The current jobs row stores submission time and current status, but cannot explain when execution started or finished. M3 already requires retry attempt history. The developer proposed whether from/to/timestamp history is sufficient.

**Options** Keep one jobs table with current status and optional execution timestamps; add per-attempt timing and outcomes for M3; add a general state-transition history with from_status, to_status, and changed_at; or move jobs between separate queued/running tables. Developer suggested that a single jobs table with attempt history is sufficient for M3, and that a general transition history or separate queued/running tables would be overengineering.

**Decision** Proposed direction: retain one jobs row as the current state source and use M3's required attempt history for execution timing and outcomes. Consider an attempt number, start/finish times, and safe delivery outcome details during schema review; exact columns and the meaning of start time remain open. A claim timestamp records entry into RUNNING, which is distinct from HTTP start time. Do not add job-level timing columns that duplicate attempt data without a concrete query requirement.

A general transition history answers when state changed but does not by itself explain each HTTP attempt or failure. Add it only if auditing every transition becomes an approved requirement. Separate queued/running tables add row movement and transactional coordination without solving a current need; this would be overengineering for the current milestones.

**Consequences** Queue membership is represented by jobs.status. Attempt history can explain retries and durations while completion persists the attempt outcome and next job state together, as required by M3. Completed history alone cannot prove an unfinished attempt never ran; crash recovery remains a separate extension. No timestamps, tables, migrations, or retry behavior are added to M2.

**Verification** Documentation proposal only. At M3 review, define which timing questions must be answered and the exact timestamp boundaries. Validate approved timing and retry-history behavior against PostgreSQL as part of M3 acceptance. No new checks are required for this documentation change.
