package ru.arbuzova.recommendations;

import java.sql.Array;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

final class JdbcRecommendationRepository implements RecommendationRepository {
    private static final long HISTORY_DAYS = 14;

    private final String url;
    private final Properties settings;

    JdbcRecommendationRepository(String url, Properties settings) {
        this.url = url;
        this.settings = settings;
    }

    @Override
    public Input read(long userId, Instant asOf) throws SQLException {
        OffsetDateTime end = asOf.atOffset(ZoneOffset.UTC);
        OffsetDateTime start = end.minusDays(HISTORY_DAYS);

        try (Connection connection = DriverManager.getConnection(url, settings)) {
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);

            checkListener(connection, userId);
            List<PreferenceSignal> signals = new ArrayList<>();
            readAttempts(connection, userId, start, end, signals);
            readFavorites(connection, userId, start, end, signals);
            Map<Long, Track> catalog = readCatalog(connection);
            connection.commit();
            return new Input(catalog, signals);
        }
    }

    private void checkListener(Connection connection, long userId) throws SQLException {
        try (var query = connection.prepareStatement("SELECT id FROM app_user WHERE id = ?")) {
            query.setLong(1, userId);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("Слушатель " + userId + " отсутствует в базе.");
                }
            }
        }
    }

    private void readAttempts(Connection connection, long userId, OffsetDateTime start, OffsetDateTime end,
                              List<PreferenceSignal> signals) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT track_id, started_at, duration_ms, listened_ms, state
                FROM listening_history
                WHERE user_id = ? AND started_at BETWEEN ? AND ?
                """)) {
            bindWindow(query, userId, start, end);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    signals.add(new ListeningAttempt(
                            rows.getLong("track_id"),
                            rows.getObject("started_at", OffsetDateTime.class).toInstant(),
                            rows.getLong("listened_ms"),
                            rows.getLong("duration_ms"),
                            "SKIPPED".equals(rows.getString("state"))
                    ));
                }
            }
        }
    }

    private void readFavorites(Connection connection, long userId, OffsetDateTime start, OffsetDateTime end,
                               List<PreferenceSignal> signals) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT track_id, added_at
                FROM favorite_track
                WHERE user_id = ? AND added_at BETWEEN ? AND ?
                """)) {
            bindWindow(query, userId, start, end);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    signals.add(new Favorite(rows.getLong("track_id"),
                            rows.getObject("added_at", OffsetDateTime.class).toInstant()));
                }
            }
        }
    }

    private void bindWindow(PreparedStatement query, long userId, OffsetDateTime start, OffsetDateTime end)
            throws SQLException {
        query.setLong(1, userId);
        query.setObject(2, start);
        query.setObject(3, end);
    }

    private Map<Long, Track> readCatalog(Connection connection) throws SQLException {
        Map<Long, Track> catalog = new HashMap<>();
        try (var query = connection.prepareStatement("""
                SELECT t.id, t.title, t.genre_id, t.is_archived,
                    array_agg(at.artist_id) FILTER (WHERE at.artist_id IS NOT NULL) AS artist_ids
                FROM track AS t
                LEFT JOIN artist_track AS at ON at.track_id = t.id
                GROUP BY t.id
                """);
             var rows = query.executeQuery()) {
            while (rows.next()) {
                long id = rows.getLong("id");
                catalog.put(id, new Track(id, rows.getLong("genre_id"), rows.getString("title"),
                        rows.getBoolean("is_archived"), artistIds(rows.getArray("artist_ids"))));
            }
        }
        return catalog;
    }

    private List<Long> artistIds(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        try {
            return List.of((Long[]) array.getArray());
        } finally {
            array.free();
        }
    }
}
