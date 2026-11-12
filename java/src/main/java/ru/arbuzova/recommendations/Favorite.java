package ru.arbuzova.recommendations;

import java.time.Instant;

final class Favorite extends PreferenceSignal {
    Favorite(long trackId, Instant addedAt) {
        super(trackId, addedAt);
    }

    @Override
    int weight() {
        return 2;
    }
}
