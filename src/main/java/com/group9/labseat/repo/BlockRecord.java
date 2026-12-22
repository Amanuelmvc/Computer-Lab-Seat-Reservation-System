package com.group9.labseat.repo;

import java.time.DayOfWeek;

/** Persisted view of one schedule block (weekly pattern or one-off closure). */
public record BlockRecord(long id, String labId, String reason, boolean weekly,
        DayOfWeek day, Integer startMinute, Integer endMinute, Long startMs, Long endMs) {
}
