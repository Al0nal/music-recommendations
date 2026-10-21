from datetime import UTC, timedelta

from psycopg.rows import dict_row

HISTORY_WINDOW = timedelta(days=14)


def read_inputs(connection, user_id, as_of):
    end = as_of.astimezone(UTC)
    start = end - HISTORY_WINDOW
    with connection.cursor(row_factory=dict_row) as cursor:
        cursor.execute("SELECT id FROM app_user WHERE id = %s", (user_id,))
        if cursor.fetchone() is None:
            raise LookupError(f"Слушатель {user_id} отсутствует в базе.")

        cursor.execute(
            """
            SELECT track_id, started_at, duration_ms, listened_ms, state
            FROM listening_history
            WHERE user_id = %s AND started_at BETWEEN %s AND %s
            """,
            (user_id, start, end),
        )
        attempts = cursor.fetchall()

        cursor.execute(
            """
            SELECT track_id FROM favorite_track
            WHERE user_id = %s AND added_at BETWEEN %s AND %s
            """,
            (user_id, start, end),
        )
        favorites = [row["track_id"] for row in cursor]

        cursor.execute(
            """
            SELECT t.id, t.title, t.genre_id, t.is_archived,
                array_agg(at.artist_id) FILTER (WHERE at.artist_id IS NOT NULL) AS artist_ids
            FROM track AS t
            LEFT JOIN artist_track AS at ON at.track_id = t.id
            GROUP BY t.id
            """
        )
        catalog = {}
        for track in cursor:
            if not track["artist_ids"]:
                raise ValueError(f'В каталоге у трека {track["id"]} отсутствует исполнитель.')
            catalog[track["id"]] = track

    return catalog, attempts, favorites
