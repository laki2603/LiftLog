-- Aggregate version and mutation key make snapshot sync transactional and retry-safe.
CREATE TABLE workout_snapshot (
    owner_id VARCHAR(128) NOT NULL,
    workout_id VARCHAR(128) NOT NULL,
    version BIGINT NOT NULL CHECK (version > 0),
    operation_id VARCHAR(128) NOT NULL,
    deleted BOOLEAN NOT NULL,
    payload JSONB NOT NULL,
    started_at BIGINT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (owner_id, workout_id)
);
CREATE INDEX workout_snapshot_owner_date ON workout_snapshot(owner_id, started_at DESC);
CREATE TABLE ai_usage (
    owner_id VARCHAR(128) NOT NULL,
    usage_day DATE NOT NULL,
    request_count INTEGER NOT NULL CHECK (request_count >= 0),
    PRIMARY KEY (owner_id, usage_day)
);
