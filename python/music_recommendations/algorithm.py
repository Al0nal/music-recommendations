from collections import Counter, deque
from datetime import UTC
from itertools import groupby

LIMIT = 12


def listening_weight(attempt):
    listened = attempt["listened_ms"]
    duration = attempt["duration_ms"]
    if 2 * listened >= duration:
        return 3
    if attempt["state"] == "SKIPPED" and 10 * listened < 3 * duration:
        return -1
    return 0


def build_profile(catalog, attempts, favorites):
    track_points = Counter()
    seen = set()
    for attempt in attempts:
        weight = listening_weight(attempt)
        if weight == 0:
            continue
        track_id = attempt["track_id"]
        date = attempt["started_at"].astimezone(UTC).date()
        signal = (track_id, date, weight)
        if signal not in seen:
            seen.add(signal)
            track_points[track_id] += weight

    for track_id in favorites:
        track_points[track_id] += 2

    genres = Counter()
    artists = Counter()
    for track_id, points in track_points.items():
        track = catalog[track_id]
        genres[track["genre_id"]] += points
        for artist_id in track["artist_ids"]:
            artists[artist_id] += points
    return genres, artists


def score_catalog(catalog, genres, artists):
    return {
        track_id: genres[track["genre_id"]] + max(artists[artist_id] for artist_id in track["artist_ids"])
        for track_id, track in catalog.items()
        if not track["is_archived"]
    }


def select_tracks(catalog, scores):
    positive = [track_id for track_id, score in scores.items() if score > 0]
    if positive:
        positive.sort(key=lambda track_id: (-scores[track_id], track_id))
        return "PERSONALIZED", positive[:LIMIT]

    neutral = [track_id for track_id, score in scores.items() if score == 0]
    if not neutral:
        return "EMPTY", []

    def genre_id(track_id):
        return catalog[track_id]["genre_id"]

    neutral.sort(key=lambda track_id: (genre_id(track_id), track_id))
    queues = deque(deque(group) for _, group in groupby(neutral, key=genre_id))
    selected = []
    while queues and len(selected) < LIMIT:
        genre = queues.popleft()
        selected.append(genre.popleft())
        if genre:
            queues.append(genre)
    return "STARTER", selected


def recommend(catalog, attempts, favorites):
    genres, artists = build_profile(catalog, attempts, favorites)
    scores = score_catalog(catalog, genres, artists)
    status, track_ids = select_tracks(catalog, scores)
    return {
        "status": status,
        "tracks": [
            {"id": track_id, "title": catalog[track_id]["title"], "score": scores[track_id]}
            for track_id in track_ids
        ],
    }
