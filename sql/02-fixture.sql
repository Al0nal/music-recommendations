CREATE TEMP TABLE fixture_document (content jsonb NOT NULL) ON COMMIT DROP;
INSERT INTO fixture_document VALUES (pg_read_file('/practice/data/fixture.json')::jsonb);

INSERT INTO app_user (id)
SELECT item.id
FROM fixture_document AS fixture,
    jsonb_to_recordset(fixture.content -> 'users') AS item(id bigint)
ON CONFLICT (id) DO NOTHING;

INSERT INTO genre (id, name)
SELECT item.id, item.name
FROM fixture_document AS fixture,
    jsonb_to_recordset(fixture.content -> 'genres') AS item(id bigint, name text)
ON CONFLICT (id) DO NOTHING;

INSERT INTO artist (id, nickname)
SELECT item.id, item.nickname
FROM fixture_document AS fixture,
    jsonb_to_recordset(fixture.content -> 'artists') AS item(id bigint, nickname text)
ON CONFLICT (id) DO NOTHING;

INSERT INTO track (id, genre_id, title, duration_ms, is_archived)
SELECT item.id, item.genre_id, item.title, item.duration_ms, item.is_archived
FROM fixture_document AS fixture,
    jsonb_to_recordset(fixture.content -> 'tracks') AS item(
        id bigint, genre_id bigint, title text, duration_ms bigint, is_archived boolean
    )
ON CONFLICT (id) DO NOTHING;

INSERT INTO artist_track (track_id, artist_id)
SELECT item.track_id, item.artist_id
FROM fixture_document AS fixture,
    jsonb_to_recordset(fixture.content -> 'artist_tracks') AS item(track_id bigint, artist_id bigint)
ON CONFLICT (track_id, artist_id) DO NOTHING;

INSERT INTO listening_history (user_id, attempt_id, track_id, started_at, duration_ms, listened_ms, state)
SELECT item.user_id, item.attempt_id, item.track_id, item.started_at, item.duration_ms, item.listened_ms, item.state
FROM fixture_document AS fixture,
    jsonb_to_recordset(fixture.content -> 'listening_history') AS item(
        user_id bigint, attempt_id uuid, track_id bigint, started_at timestamptz,
        duration_ms bigint, listened_ms bigint, state text
    )
ON CONFLICT (user_id, attempt_id) DO NOTHING;

INSERT INTO favorite_track (user_id, track_id, added_at)
SELECT item.user_id, item.track_id, item.added_at
FROM fixture_document AS fixture,
    jsonb_to_recordset(fixture.content -> 'favorite_tracks') AS item(
        user_id bigint, track_id bigint, added_at timestamptz
    )
ON CONFLICT (user_id, track_id) DO NOTHING;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM track
        WHERE NOT EXISTS (SELECT 1 FROM artist_track WHERE artist_track.track_id = track.id)
    ) THEN
        RAISE EXCEPTION 'Each track must have at least one artist';
    END IF;
END
$$;
