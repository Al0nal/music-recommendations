package ru.arbuzova.recommendations;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

interface RecommendationRepository {
    Input read(long userId, Instant asOf) throws SQLException;

    record Input(Map<Long, Track> catalog, List<PreferenceSignal> signals) {
    }
}
