package ru.arbuzova.recommendations;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Map;
import java.util.Properties;

public final class Main {
    private static final Instant MIN_AS_OF = Instant.parse("0001-01-15T00:00:00Z");
    private static final Instant MAX_AS_OF = Instant.parse("9999-12-31T23:59:59.999999Z");
    private static final String USAGE = "Запуск Java-версии: --user-id ID [--as-of МОМЕНТ_ISO_8601]";
    private static final String INVALID_TIME =
            "Укажите момент расчёта в формате ISO 8601 с часовым поясом, например 2026-12-14T12:00:00Z.";

    private Main() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    private static int run(String[] args) {
        if (Arrays.asList(args).contains("--help") || Arrays.asList(args).contains("-h")) {
            System.out.println(USAGE);
            return 0;
        }

        Arguments arguments;
        try {
            arguments = parse(args);
        } catch (IllegalArgumentException error) {
            System.err.println(USAGE);
            System.err.println(error.getMessage());
            return 2;
        }

        try {
            var service = new RecommendationService(repository(System.getenv()));
            var result = service.recommend(arguments.userId(), arguments.asOf());
            System.out.println(new ObjectMapper().writeValueAsString(result));
            return 0;
        } catch (SQLException | IllegalArgumentException | JsonProcessingException error) {
            System.err.println("Ошибка расчёта подборки. " + error.getMessage());
            return 1;
        }
    }

    private static Arguments parse(String[] args) {
        Long userId = null;
        Instant asOf = Instant.now().truncatedTo(ChronoUnit.MICROS);
        for (int i = 0; i < args.length; i++) {
            String[] option = args[i].split("=", 2);
            String key = option[0];
            if (!key.equals("--user-id") && !key.equals("--as-of")) {
                throw new IllegalArgumentException("Неизвестный параметр " + key + ".");
            }
            String value;
            if (option.length == 2) {
                value = option[1];
            } else {
                if (i + 1 == args.length || args[i + 1].startsWith("--")) {
                    throw new IllegalArgumentException("Укажите значение параметра " + key + ".");
                }
                value = args[++i];
            }
            if (key.equals("--user-id")) {
                userId = parseUserId(value);
            } else {
                asOf = parseAsOf(value);
            }
        }
        if (userId == null) {
            throw new IllegalArgumentException("Укажите ID слушателя через --user-id.");
        }
        return new Arguments(userId, asOf);
    }

    private static long parseUserId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // The same message covers invalid, negative and out-of-range values.
        }
        throw new IllegalArgumentException("ID слушателя должен быть положительным числом в диапазоне bigint.");
    }

    private static Instant parseAsOf(String value) {
        try {
            Instant parsed = OffsetDateTime.parse(value).toInstant().truncatedTo(ChronoUnit.MICROS);
            if (!parsed.isBefore(MIN_AS_OF) && !parsed.isAfter(MAX_AS_OF)) {
                return parsed;
            }
        } catch (DateTimeParseException ignored) {
            // Missing or malformed offsets use the same message as out-of-range dates.
        }
        throw new IllegalArgumentException(INVALID_TIME);
    }

    private static RecommendationRepository repository(Map<String, String> env) {
        String host = env.getOrDefault("PGHOST", "localhost");
        String port = env.getOrDefault("PGPORT", "5432");
        String database = env.getOrDefault("PGDATABASE", "music_recommendations");
        var settings = new Properties();
        settings.setProperty("user", env.getOrDefault("PGUSER", "music_app"));
        if (env.containsKey("PGPASSWORD")) {
            settings.setProperty("password", env.get("PGPASSWORD"));
        }
        settings.setProperty("connectTimeout", "5");
        return new JdbcRecommendationRepository("jdbc:postgresql://" + host + ":" + port + "/" + database, settings);
    }

    private record Arguments(long userId, Instant asOf) {
    }
}
