package com.group9.labseat.repo;

/**
 * One booking. Times are UTC epoch milliseconds; {@code endMs == null} marks an
 * open-ended walk-in booking that stays active until it is cancelled.
 */
public record BookingRecord(long id, String labId, int seatNumber, String studentId,
        long startMs, Long endMs, String state, long createdMs, Long decidedMs, String note,
        String recordedAt) {

    public BookingRecord(long id, String labId, int seatNumber, String studentId,
            long startMs, Long endMs, String state, long createdMs, Long decidedMs,
            String note) {
        this(id, labId, seatNumber, studentId, startMs, endMs, state, createdMs, decidedMs,
                note, null);
    }

    public BookingRecord withId(long newId) {
        return new BookingRecord(newId, labId, seatNumber, studentId, startMs, endMs,
                state, createdMs, decidedMs, note, recordedAt);
    }

    public BookingRecord withState(String newState, Long decidedAtMs, String newNote) {
        return new BookingRecord(id, labId, seatNumber, studentId, startMs, endMs,
                newState, createdMs, decidedAtMs, newNote, recordedAt);
    }
}
