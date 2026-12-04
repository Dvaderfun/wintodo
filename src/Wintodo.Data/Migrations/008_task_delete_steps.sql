CREATE TABLE task_deleted_steps (
    parent_uid TEXT NOT NULL REFERENCES tasks(uid) ON DELETE CASCADE,
    step_uid TEXT NOT NULL REFERENCES tasks(uid) ON DELETE CASCADE,
    deletion_sequence INTEGER NOT NULL,
    parent_sequence INTEGER NOT NULL,
    PRIMARY KEY (parent_uid, step_uid)
) WITHOUT ROWID;

INSERT INTO schema_version(version, applied_utc)
VALUES (8, strftime('%Y-%m-%dT%H:%M:%fZ', 'now'));
