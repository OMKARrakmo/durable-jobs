CREATE TABLE jobs (
    id uuid PRIMARY KEY,
    payload jsonb NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT jobs_payload_object_check CHECK (jsonb_typeof(payload) = 'object'),
    CONSTRAINT jobs_status_check CHECK (status IN ('QUEUED'))
);
