package ru.arbuzova.recommendations;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

import ru.arbuzova.recommendations.Recommendation.ScoredTrack;
import ru.arbuzova.recommendations.Recommendation.Status;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecommendationServiceTest {
    private static final Instant AS_OF = Instant.parse("2026-12-14T12:00:00Z");
    private static final Instant SAME_DAY = Instant.parse("2026-12-05T12:00:00Z");

    @Test
    void appliesExactThresholdsForFullBigintRange() {
        assertEquals(3, listening(50, 100, true).weight());
        assertEquals(0, listening(49, 100, false).weight());
        assertEquals(0, listening(30, 100, true).weight());
        assertEquals(-1, listening(29, 100, true).weight());
        assertEquals(0, listening(29, 100, false).weight());

        long duration = Long.MAX_VALUE;
        long half = duration / 2;
        long belowThirtyPercent = 2_767_011_611_056_432_742L;
        assertEquals(0, listening(half, duration, true).weight());
        assertEquals(3, listening(half + 1, duration, false).weight());
        assertEquals(-1, listening(belowThirtyPercent, duration, true).weight());
        assertEquals(0, listening(belowThirtyPercent + 1, duration, true).weight());
    }

    @Test
    void countsEachWeightOncePerUtcDayAndUsesArchivedHistory() throws SQLException {
        var catalog = Map.of(
                101L, track(101, 1, false, 1L),
                102L, track(102, 1, false, 2L),
                104L, track(104, 1, false, 1L, 2L),
                105L, track(105, 1, true, 1L)
        );
        List<PreferenceSignal> signals = List.of(
                new ListeningAttempt(105, SAME_DAY, 50, 100, false),
                new ListeningAttempt(105, OffsetDateTime.parse("2026-12-06T01:00:00+03:00").toInstant(), 90, 100, false),
                new ListeningAttempt(105, SAME_DAY, 20, 100, true),
                new ListeningAttempt(105, SAME_DAY, 10, 100, true),
                new ListeningAttempt(105, Instant.parse("2026-12-06T12:00:00Z"), 60, 100, false),
                new Favorite(102, SAME_DAY)
        );

        Recommendation result = recommend(catalog, signals);

        assertEquals(Status.PERSONALIZED, result.status());
        assertEquals(List.of(101L, 104L, 102L), ids(result));
        assertEquals(List.of(12L, 12L, 9L), result.tracks().stream().map(ScoredTrack::score).toList());
    }

    @Test
    void starterAlternatesGenresAndExcludesNegativeScores() throws SQLException {
        Map<Long, Track> catalog = new HashMap<>(twoGenres());
        catalog.put(15L, track(15, 3, false, 3L));

        Recommendation result = recommend(catalog, List.of(new ListeningAttempt(15, SAME_DAY, 20, 100, true)));

        assertEquals(Status.STARTER, result.status());
        assertEquals(List.of(1L, 8L, 2L, 9L, 3L, 10L, 4L, 11L, 5L, 12L, 6L, 13L), ids(result));
    }

    @Test
    void limitsPersonalizedResultsAndOrdersTiedScoresById() throws SQLException {
        Recommendation result = recommend(twoGenres(), List.of(new Favorite(1, SAME_DAY)));

        assertEquals(Status.PERSONALIZED, result.status());
        assertEquals(LongStream.rangeClosed(1, 12).boxed().toList(), ids(result));
    }

    @Test
    void reportsEmptyWhenOnlyArchivedTracksRemain() throws SQLException {
        Recommendation result = recommend(Map.of(1L, track(1, 1, true, 1L)), List.of(new Favorite(1, SAME_DAY)));

        assertEquals(Status.EMPTY, result.status());
        assertEquals(List.of(), result.tracks());
    }

    private static ListeningAttempt listening(long listened, long duration, boolean skipped) {
        return new ListeningAttempt(1, SAME_DAY, listened, duration, skipped);
    }

    private static Map<Long, Track> twoGenres() {
        Map<Long, Track> catalog = new HashMap<>();
        for (long id = 14; id > 0; id--) {
            catalog.put(id, track(id, id <= 7 ? 1 : 2, false, 1L));
        }
        return catalog;
    }

    private static Track track(long id, long genreId, boolean archived, Long... artistIds) {
        return new Track(id, genreId, "Трек " + id, archived, List.of(artistIds));
    }

    private static Recommendation recommend(Map<Long, Track> catalog, List<PreferenceSignal> signals) throws SQLException {
        var service = new RecommendationService((userId, asOf) -> new RecommendationRepository.Input(catalog, signals));
        return service.recommend(1, AS_OF);
    }

    private static List<Long> ids(Recommendation result) {
        return result.tracks().stream().map(ScoredTrack::id).toList();
    }
}
