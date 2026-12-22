package com.group9.labseat;

import java.time.DayOfWeek;
import java.time.Instant;

/**
 * A block on the schedule. A weekly block recurs every week on one weekday
 * between two minutes of the day (in the lab's zone); a closure is a one-off
 * range and can span labs ({@code labId == null} means every lab). Bookings
 * inside a block are refused, and a new closure cancels conflicting bookings
 * with zero penalty.
 */
public final class ScheduleBlock {

    private final long id;
    private final String labId;
    private final String reason;
    private final boolean weekly;
    private final DayOfWeek day;
    private final int startMinute;
    private final int endMinute;
    private final Long startMs;
    private final Long endMs;

    public ScheduleBlock(long id, String labId, String reason, boolean weekly,
            DayOfWeek day, int startMinute, int endMinute, Long startMs, Long endMs) {
        this.id = id;
        this.labId = labId;
        this.reason = reason;
        this.weekly = weekly;
        this.day = day;
        this.startMinute = startMinute;
        this.endMinute = endMinute;
        this.startMs = startMs;
        this.endMs = endMs;
    }

    public long getId() {
        return id;
    }

    public String getLabId() {
        return labId;
    }

    public String getReason() {
        return reason;
    }

    public boolean isWeekly() {
        return weekly;
    }

    public DayOfWeek getDay() {
        return day;
    }

    public int getStartMinute() {
        return startMinute;
    }

    public int getEndMinute() {
        return endMinute;
    }

    public Long getStartMs() {
        return startMs;
    }

    public Long getEndMs() {
        return endMs;
    }

    /** True when the block covers the given moment (weekly blocks use the lab zone). */
    public boolean covers(String labId, Instant moment, ZoneResolver zoneOf) {
        if (this.labId != null && !this.labId.equalsIgnoreCase(labId)) {
            return false;
        }
        if (weekly) {
            java.time.ZonedDateTime time = moment.atZone(zoneOf.zoneOf(labId));
            if (time.getDayOfWeek() != day) {
                return false;
            }
            int minute = time.getHour() * 60 + time.getMinute();
            if (endMinute > startMinute) {
                return minute >= startMinute && minute < endMinute;
            }
            return minute >= startMinute || minute < endMinute;
        }
        long t = moment.toEpochMilli();
        return t >= startMs && t < endMs;
    }

    /** Supplies the zone of a lab so weekly blocks resolve in local time. */
    public interface ZoneResolver {
        java.time.ZoneId zoneOf(String labId);
    }
}
