package ru.arbuzova.recommendations;

import java.time.Instant;

abstract sealed class PreferenceSignal permits ListeningAttempt, Favorite {
    private final long trackId;
    private final Instant occurredAt;

    PreferenceSignal(long trackId, Instant occurredAt) {
        this.trackId = trackId;
        this.occurredAt = occurredAt;
    }

    long trackId() {
        return trackId;
    }

    Instant occurredAt() {
        return occurredAt;
    }

    abstract int weight();
}
