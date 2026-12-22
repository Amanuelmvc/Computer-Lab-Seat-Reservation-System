package com.group9.labseat.repo;

import java.util.List;

/** Persisted view of one lab with its seats and schedule, shared by every storage implementation. */
public record LabRecord(String id, String name, String zoneId, List<SeatRecord> seats,
        ScheduleSpec schedule) {

    public LabRecord(String id, String name, String zoneId, List<SeatRecord> seats) {
        this(id, name, zoneId, seats, ScheduleSpec.DEFAULT);
    }

    /** The lab's opening hours, closed weekdays and holidays. */
    public record ScheduleSpec(int openMinute, int closeMinute, String closedDays,
            String holidays) {
        public static final ScheduleSpec DEFAULT =
                new ScheduleSpec(480, 1320, "", "");
    }
}
