ALTER TABLE jobs
    DROP CONSTRAINT jobs_status_check;

ALTER TABLE jobs
    ADD COLUMN next_attempt_at timestamptz,
    ADD COLUMN max_attempts integer,
    ADD CONSTRAINT jobs_status_check
        CHECK (status IN ('QUEUED', 'RUNNING', 'RETRY_WAIT', 'SUCCEEDED', 'FAILED')),
    ADD CONSTRAINT jobs_retry_due_check
        CHECK ((status = 'RETRY_WAIT') = (next_attempt_at IS NOT NULL)),
    ADD CONSTRAINT jobs_max_attempts_check
        CHECK (max_attempts IS NULL OR max_attempts >= 1);

CREATE TABLE job_attempts (
    id uuid PRIMARY KEY,
    job_id uuid NOT NULL REFERENCES jobs (id),
    attempt_number integer NOT NULL,
    claimed_at timestamptz NOT NULL,
    finished_at timestamptz,
    outcome varchar(20),
    http_status integer,
    reason_code varchar(64),
    CONSTRAINT job_attempts_job_number_unique UNIQUE (job_id, attempt_number),
    CONSTRAINT job_attempts_number_check CHECK (attempt_number >= 1),
    CONSTRAINT job_attempts_result_check CHECK (
        (finished_at IS NULL AND outcome IS NULL AND http_status IS NULL AND reason_code IS NULL)
        OR
        (finished_at IS NOT NULL AND outcome IS NOT NULL
            AND outcome IN ('SUCCEEDED', 'RETRYABLE_FAILURE', 'PERMANENT_FAILURE'))
    ),
    CONSTRAINT job_attempts_http_status_check
        CHECK (http_status IS NULL OR http_status BETWEEN 100 AND 599),
    CONSTRAINT job_attempts_reason_code_check
        CHECK (reason_code IS NULL OR reason_code ~ '^[A-Z][A-Z0-9_]{0,63}$')
);
