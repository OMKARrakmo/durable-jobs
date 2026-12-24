CREATE TABLE webhook_receipts (
    event_id uuid PRIMARY KEY
);

CREATE TABLE webhook_counter (
    id integer PRIMARY KEY CHECK (id = 1),
    effect_count bigint NOT NULL
);

INSERT INTO webhook_counter (id, effect_count) VALUES (1, 0);
