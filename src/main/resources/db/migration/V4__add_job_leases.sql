ALTER TABLE jobs
    ADD COLUMN current_attempt_id uuid,
    ADD COLUMN lease_expires_at timestamptz,
    ADD CONSTRAINT jobs_lease_ownership_check CHECK (
        (status = 'RUNNING' AND current_attempt_id IS NOT NULL AND lease_expires_at IS NOT NULL)
        OR
        (status <> 'RUNNING' AND current_attempt_id IS NULL AND lease_expires_at IS NULL)
    );

CREATE INDEX jobs_running_lease_expiry_idx
    ON jobs (lease_expires_at, id)
    WHERE status = 'RUNNING';
