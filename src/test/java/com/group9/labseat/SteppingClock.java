package com.group9.labseat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/** Test clock that the test can move deterministically; never sleeps. */
public final class SteppingClock extends Clock {

    private Instant now;
    private final ZoneId zone;

    public SteppingClock(Instant start) {
        this(start, ZoneId.of("UTC"));
    }

    public SteppingClock(Instant start, ZoneId zone) {
        this.now = start;
        this.zone = zone;
    }

    public void set(Instant instant) {
        this.now = instant;
    }

    public void advance(Duration duration) {
        this.now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return new SteppingClock(now, newZone);
    }

    @Override
    public Instant instant() {
        return now;
    }
}
