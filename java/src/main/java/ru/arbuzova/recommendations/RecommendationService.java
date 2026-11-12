package ru.arbuzova.recommendations;

import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import ru.arbuzova.recommendations.Recommendation.ScoredTrack;
import ru.arbuzova.recommendations.Recommendation.Status;

final class RecommendationService {
    private static final int LIMIT = 12;
    private static final Comparator<ScoredTrack> BY_SCORE = Comparator
            .comparingLong(ScoredTrack::score).reversed().thenComparingLong(ScoredTrack::id);

    private final RecommendationRepository repository;

    RecommendationService(RecommendationRepository repository) {
        this.repository = repository;
    }

    Recommendation recommend(long userId, Instant asOf) throws SQLException {
        var input = repository.read(userId, asOf);
        var profile = buildProfile(input);
        List<ScoredTrack> positive = new ArrayList<>();
        List<ScoredTrack> neutral = new ArrayList<>();

        for (Track track : input.catalog().values()) {
            if (track.archived()) {
                continue;
            }
            long score = profile.score(track);
            if (score > 0) {
                positive.add(new ScoredTrack(track.id(), track.title(), score));
            } else if (score == 0) {
                neutral.add(new ScoredTrack(track.id(), track.title(), score));
            }
        }

        if (!positive.isEmpty()) {
            positive.sort(BY_SCORE);
            return new Recommendation(Status.PERSONALIZED, positive.subList(0, Math.min(LIMIT, positive.size())));
        }
        if (neutral.isEmpty()) {
            return new Recommendation(Status.EMPTY, List.of());
        }
        return new Recommendation(Status.STARTER, starterTracks(neutral, input.catalog()));
    }

    private Profile buildProfile(RecommendationRepository.Input input) {
        Map<Long, Long> pointsByTrack = new HashMap<>();
        Set<ListeningKey> seen = new HashSet<>();

        for (PreferenceSignal signal : input.signals()) {
            int weight = signal.weight();
            if (weight == 0) {
                continue;
            }
            long trackId = signal.trackId();
            if (signal instanceof ListeningAttempt) {
                LocalDate day = signal.occurredAt().atOffset(ZoneOffset.UTC).toLocalDate();
                if (!seen.add(new ListeningKey(trackId, day, weight))) {
                    continue;
                }
            }
            pointsByTrack.merge(trackId, (long) weight, Long::sum);
        }

        Map<Long, Long> genres = new HashMap<>();
        Map<Long, Long> artists = new HashMap<>();
        pointsByTrack.forEach((trackId, points) -> {
            Track track = input.catalog().get(trackId);
            genres.merge(track.genreId(), points, Long::sum);
            for (long artistId : track.artistIds()) {
                artists.merge(artistId, points, Long::sum);
            }
        });
        return new Profile(genres, artists);
    }

    private List<ScoredTrack> starterTracks(List<ScoredTrack> neutral, Map<Long, Track> catalog) {
        neutral.sort(Comparator.comparingLong(ScoredTrack::id));
        Map<Long, ArrayDeque<ScoredTrack>> byGenre = new TreeMap<>();
        for (ScoredTrack item : neutral) {
            long genreId = catalog.get(item.id()).genreId();
            byGenre.computeIfAbsent(genreId, ignored -> new ArrayDeque<>()).addLast(item);
        }

        var genres = new ArrayDeque<>(byGenre.values());
        List<ScoredTrack> selected = new ArrayList<>(LIMIT);
        while (!genres.isEmpty() && selected.size() < LIMIT) {
            var genre = genres.removeFirst();
            selected.add(genre.removeFirst());
            if (!genre.isEmpty()) {
                genres.addLast(genre);
            }
        }
        return selected;
    }

    private record ListeningKey(long trackId, LocalDate day, int weight) {
    }

    private record Profile(Map<Long, Long> genres, Map<Long, Long> artists) {
        long score(Track track) {
            long artistScore = track.artistIds().stream()
                    .mapToLong(artistId -> artists.getOrDefault(artistId, 0L))
                    .max().orElseThrow();
            return genres.getOrDefault(track.genreId(), 0L) + artistScore;
        }
    }
}
