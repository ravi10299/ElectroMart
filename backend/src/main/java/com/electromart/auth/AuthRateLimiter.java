package com.electromart.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** Single-node fixed windows, bounded storage; full storage fails closed. */
public final class AuthRateLimiter {
    private static final int MAX_BUCKETS = 5000;
    private final Clock clock;
    private final Map<Key, Bucket> buckets = new HashMap<>();
    private long calls;
    public AuthRateLimiter(Clock clock) { this.clock = clock; }

    public synchronized void check(String category, String key, int limit, Duration window) {
        if (category == null || key == null || key.length() > 128 || limit < 1
                || window.isZero() || window.isNegative()) throw new IllegalArgumentException("Invalid limiter configuration.");
        Instant now = clock.instant();
        if (++calls % 100 == 0 || buckets.size() >= MAX_BUCKETS)
            buckets.values().removeIf(bucket -> !now.isBefore(bucket.until));
        Key id = new Key(category, key);
        Bucket bucket = buckets.get(id);
        if (bucket == null || !now.isBefore(bucket.until)) {
            if (bucket == null && buckets.size() >= MAX_BUCKETS) throw limited(60);
            bucket = new Bucket(now.plus(window));
            buckets.put(id, bucket);
        }
        if (bucket.count >= limit) {
            long seconds = Math.max(1, (Duration.between(now, bucket.until).toMillis() + 999) / 1000);
            throw limited((int) Math.min(seconds, Integer.MAX_VALUE));
        }
        bucket.count++;
    }

    private static AuthFailure limited(int seconds) {
        return new AuthFailure(429, "RATE_LIMITED", "Too many authentication attempts. Try again later.", seconds);
    }
    private record Key(String category, String value) {}
    private static final class Bucket {
        final Instant until;
        int count;
        Bucket(Instant until) { this.until = until; }
    }
}
