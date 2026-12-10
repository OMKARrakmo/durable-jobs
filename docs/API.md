# API planning

The foundation exposes no job endpoints. The approved project brief identifies two M1 operations.

| Planned operation | Intended behavior |
|---|---|
| POST /api/jobs | Validate a webhook job submission, generate a UUID, and return 202 after the database commit. |
| GET /api/jobs/{id} | Retrieve persisted job information, including QUEUED for a newly submitted job. |

During M1 planning, agree on payload fields and limits, response bodies and headers, and a safe error format for malformed input and missing jobs. Add concrete Postman examples once reviewed. These planning notes describe intended behavior only.
