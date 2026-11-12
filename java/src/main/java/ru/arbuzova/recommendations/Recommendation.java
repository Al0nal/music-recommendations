package ru.arbuzova.recommendations;

import java.util.List;

public record Recommendation(Status status, List<ScoredTrack> tracks) {
    public Recommendation {
        tracks = List.copyOf(tracks);
    }

    public enum Status {
        PERSONALIZED, STARTER, EMPTY
    }

    public record ScoredTrack(long id, String title, long score) {
    }
}
