-- A disconnected calendar can only resume against the same authenticated home.
-- Pre-upgrade unlinked lists have no verifiable identity and stay local.
CREATE TABLE disconnected_calendars (
    list_id        INTEGER PRIMARY KEY REFERENCES lists(id) ON DELETE CASCADE,
    username       TEXT NOT NULL,
    principal_url  TEXT NOT NULL,
    home_set_url   TEXT NOT NULL,
    remote_url     TEXT NOT NULL,
    was_deleted    INTEGER NOT NULL,
    UNIQUE(username, principal_url, home_set_url, remote_url)
);

-- Reserve one destination before MKCALENDAR so a lost reply cannot create a
-- second calendar on retry. A reservation is not proof the server created it.
CREATE TABLE calendar_publications (
    list_id        INTEGER NOT NULL REFERENCES lists(id) ON DELETE CASCADE,
    username       TEXT NOT NULL,
    principal_url  TEXT NOT NULL,
    home_set_url   TEXT NOT NULL,
    remote_url     TEXT NOT NULL,
    proof          TEXT NOT NULL,
    PRIMARY KEY (list_id, username, principal_url, home_set_url),
    UNIQUE(username, principal_url, home_set_url, remote_url)
) WITHOUT ROWID;

INSERT INTO schema_version(version, applied_utc)
VALUES (9, strftime('%Y-%m-%dT%H:%M:%fZ', 'now'));
