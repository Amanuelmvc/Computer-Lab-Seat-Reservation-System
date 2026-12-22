package com.group9.labseat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Sliding-window lockout: after {@value #MAX_ATTEMPTS} failed sign-ins for one
 * key inside {@code LOCK_WINDOW}, further attempts are refused until the
 * window passes. The clock is injected so tests can simulate time without
 * waiting or sleeping.
 */
public class LoginThrottle {

    public static final int MAX_ATTEMPTS = 5;
    public static final Duration LOCK_WINDOW = Duration.ofMinutes(15);

    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new HashMap<>();

    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    public synchronized boolean isLocked(String key) {
        return remainingLockSeconds(key) > 0;
    }

    /** Seconds until the key unlocks; 0 when it is not locked. */
    public synchronized long remainingLockSeconds(String key) {
        Deque<Instant> attempts = failures.get(key);
        if (attempts == null) {
            return 0;
        }
        Instant now = clock.instant();
        attempts.removeIf(attempt -> attempt.isBefore(now.minus(LOCK_WINDOW)));
        if (attempts.size() < MAX_ATTEMPTS) {
            return 0;
        }
        return Math.max(1, Duration.between(now, attempts.peekFirst().plus(LOCK_WINDOW)).getSeconds());
    }

    public synchronized void onFailure(String key) {
        failures.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(clock.instant());
    }

    public synchronized void onSuccess(String key) {
        failures.remove(key);
    }
}
