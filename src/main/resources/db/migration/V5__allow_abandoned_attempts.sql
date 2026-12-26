ALTER TABLE job_attempts
    DROP CONSTRAINT job_attempts_result_check;

ALTER TABLE job_attempts
    ADD CONSTRAINT job_attempts_result_check CHECK (
        (finished_at IS NULL AND outcome IS NULL AND http_status IS NULL AND reason_code IS NULL)
        OR
        (finished_at IS NOT NULL AND outcome IS NOT NULL
            AND outcome IN ('SUCCEEDED', 'RETRYABLE_FAILURE', 'PERMANENT_FAILURE', 'ABANDONED')
            AND (outcome <> 'ABANDONED' OR http_status IS NULL))
    );
