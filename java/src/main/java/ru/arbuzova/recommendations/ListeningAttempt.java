package ru.arbuzova.recommendations;

import java.math.BigInteger;
import java.time.Instant;

final class ListeningAttempt extends PreferenceSignal {
    private static final BigInteger THREE = BigInteger.valueOf(3);

    private final long listenedMs;
    private final long durationMs;
    private final boolean manuallySkipped;

    ListeningAttempt(long trackId, Instant startedAt, long listenedMs, long durationMs, boolean manuallySkipped) {
        super(trackId, startedAt);
        this.listenedMs = listenedMs;
        this.durationMs = durationMs;
        this.manuallySkipped = manuallySkipped;
    }

    @Override
    int weight() {
        BigInteger listened = BigInteger.valueOf(listenedMs);
        BigInteger duration = BigInteger.valueOf(durationMs);
        if (listened.shiftLeft(1).compareTo(duration) >= 0) {
            return 3;
        }
        if (manuallySkipped && listened.multiply(BigInteger.TEN).compareTo(duration.multiply(THREE)) < 0) {
            return -1;
        }
        return 0;
    }
}
