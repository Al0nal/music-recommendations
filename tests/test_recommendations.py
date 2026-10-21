import json
import unittest
from datetime import datetime
from pathlib import Path
from uuid import uuid4

import psycopg

from music_recommendations.algorithm import build_profile, recommend, score_catalog, select_tracks
from music_recommendations.storage import read_inputs

FIXTURE = Path(__file__).resolve().parents[1] / "data" / "fixture.json"
ATTEMPT_FIELDS = ("user_id", "attempt_id", "track_id", "started_at", "duration_ms", "listened_ms", "state")


def add_attempt(connection, attempt):
    connection.execute(
        """
        INSERT INTO listening_history (user_id, attempt_id, track_id, started_at, duration_ms, listened_ms, state)
        VALUES (%s, %s, %s, %s, %s, %s, %s)
        """,
        tuple(attempt[field] for field in ATTEMPT_FIELDS),
    )


def apply_scenario(connection, scenario):
    user_id = scenario["user_id"]
    removed_attempts = scenario.get("remove_listening_attempt_ids", [])
    if removed_attempts:
        connection.execute(
            "DELETE FROM listening_history WHERE user_id = %s AND attempt_id = ANY(%s::uuid[])",
            (user_id, removed_attempts),
        )
    removed_favorites = scenario.get("remove_favorite_track_ids", [])
    if removed_favorites:
        connection.execute(
            "DELETE FROM favorite_track WHERE user_id = %s AND track_id = ANY(%s)",
            (user_id, removed_favorites),
        )
    for attempt in scenario.get("add_listening_history", []):
        add_attempt(connection, attempt)
    if scenario.get("archive_all_tracks"):
        connection.execute("UPDATE track SET is_archived = true")


class RecommendationTests(unittest.TestCase):
    def test_six_control_scenarios_from_postgresql(self):
        fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
        as_of = datetime.fromisoformat(fixture["as_of"])
        with psycopg.connect(autocommit=True, connect_timeout=5) as connection:
            for scenario in fixture["scenarios"]:
                with self.subTest(scenario=scenario["name"]), connection.transaction(force_rollback=True):
                    apply_scenario(connection, scenario)
                    inputs = read_inputs(connection, scenario["user_id"], as_of)
                    actual = recommend(*inputs)
                    expected = scenario["expected"]
                    self.assertEqual(expected["status"], actual["status"])
                    self.assertEqual(expected["track_ids"], [track["id"] for track in actual["tracks"]])

                    genres, artists = build_profile(*inputs)
                    scores = score_catalog(inputs[0], genres, artists)
                    for key, values in (("genre_scores", genres), ("artist_scores", artists), ("candidate_scores", scores)):
                        if key in expected:
                            self.assertEqual(expected[key], {str(id_): value for id_, value in values.items()})

    def test_closed_window_utc_day_and_archived_signals(self):
        timestamps = (
            "2026-11-30T11:59:59Z",
            "2026-11-30T12:00:00Z",
            "2026-12-01T01:00:00+03:00",
            "2026-12-14T12:00:00Z",
            "2026-12-14T12:00:01Z",
        )
        with psycopg.connect(autocommit=True, connect_timeout=5) as connection:
            with connection.transaction(force_rollback=True):
                for timestamp in timestamps:
                    add_attempt(connection, {
                        "user_id": 2, "attempt_id": uuid4(), "track_id": 105, "started_at": timestamp,
                        "duration_ms": 180000, "listened_ms": 90000, "state": "INTERRUPTED",
                    })
                as_of = datetime.fromisoformat("2026-12-14T12:00:00Z")
                catalog, attempts, favorites = read_inputs(connection, 2, as_of)
                self.assertEqual(3, len(attempts))
                result = recommend(catalog, attempts, favorites)
                self.assertEqual("PERSONALIZED", result["status"])
                self.assertEqual(
                    [(101, 12), (104, 12), (102, 6), (103, 6)],
                    [(track["id"], track["score"]) for track in result["tracks"]],
                )

    def test_result_limit_and_starter_rotation(self):
        catalog = {id_: {"genre_id": (id_ - 1) // 7 + 1} for id_ in range(1, 15)}
        self.assertEqual(
            ("PERSONALIZED", list(range(1, 13))),
            select_tracks(catalog, dict.fromkeys(catalog, 1)),
        )
        self.assertEqual(
            ("STARTER", [1, 8, 2, 9, 3, 10, 4, 11, 5, 12, 6, 13]),
            select_tracks(catalog, dict.fromkeys(catalog, 0)),
        )
