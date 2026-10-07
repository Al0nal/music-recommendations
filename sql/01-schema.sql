CREATE TABLE IF NOT EXISTS app_user (
    id bigint PRIMARY KEY CHECK (id > 0)
);

CREATE TABLE IF NOT EXISTS genre (
    id bigint PRIMARY KEY CHECK (id > 0),
    name text NOT NULL CHECK (btrim(name) <> '')
);

CREATE TABLE IF NOT EXISTS artist (
    id bigint PRIMARY KEY CHECK (id > 0),
    nickname text NOT NULL CHECK (btrim(nickname) <> '')
);

CREATE TABLE IF NOT EXISTS track (
    id bigint PRIMARY KEY CHECK (id > 0),
    genre_id bigint NOT NULL REFERENCES genre (id),
    title text NOT NULL CHECK (btrim(title) <> ''),
    duration_ms bigint NOT NULL CHECK (duration_ms > 0),
    is_archived boolean NOT NULL DEFAULT false
);

CREATE TABLE IF NOT EXISTS artist_track (
    track_id bigint NOT NULL REFERENCES track (id),
    artist_id bigint NOT NULL REFERENCES artist (id),
    PRIMARY KEY (track_id, artist_id)
);

CREATE TABLE IF NOT EXISTS listening_history (
    user_id bigint NOT NULL REFERENCES app_user (id),
    attempt_id uuid NOT NULL,
    track_id bigint NOT NULL REFERENCES track (id),
    started_at timestamptz NOT NULL,
    duration_ms bigint NOT NULL CHECK (duration_ms > 0),
    listened_ms bigint NOT NULL CHECK (listened_ms BETWEEN 0 AND duration_ms),
    state text NOT NULL CHECK (state IN ('PLAYING', 'PAUSED', 'ENDED', 'SKIPPED', 'INTERRUPTED', 'ERROR')),
    PRIMARY KEY (user_id, attempt_id)
);

CREATE TABLE IF NOT EXISTS favorite_track (
    user_id bigint NOT NULL REFERENCES app_user (id),
    track_id bigint NOT NULL REFERENCES track (id),
    added_at timestamptz NOT NULL,
    PRIMARY KEY (user_id, track_id)
);

CREATE INDEX IF NOT EXISTS listening_history_user_time_idx
    ON listening_history (user_id, started_at);
CREATE INDEX IF NOT EXISTS favorite_track_user_time_idx
    ON favorite_track (user_id, added_at);
