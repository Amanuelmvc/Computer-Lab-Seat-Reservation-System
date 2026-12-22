package com.group9.labseat;

/**
 * One booking of a seat. All times are UTC epoch milliseconds. An open-ended
 * booking ({@code endMs == null}) is a walk-in reservation that stays active
 * until it is cancelled; bounded bookings occupy the seat between start and end.
 */
public final class Booking {

    private long id;
    private String labId;
    private int seatNumber;
    private final String studentId;
    private long startMs;
    private Long endMs;
    private BookingState state;
    private final long createdMs;
    private Long decidedMs;
    private String note;
    private String recordedAt;

    public Booking(long id, String labId, int seatNumber, String studentId,
            long startMs, Long endMs, BookingState state, long createdMs) {
        if (endMs != null && endMs <= startMs) {
            throw new IllegalArgumentException("The end of a booking must be after its start.");
        }
        this.id = id;
        this.labId = labId;
        this.seatNumber = seatNumber;
        this.studentId = studentId;
        this.startMs = startMs;
        this.endMs = endMs;
        this.state = state;
        this.createdMs = createdMs;
    }

    public long getId() {
        return id;
    }

    public String getLabId() {
        return labId;
    }

    public int getSeatNumber() {
        return seatNumber;
    }

    public String getStudentId() {
        return studentId;
    }

    public long getStartMs() {
        return startMs;
    }

    /** Null for an open-ended walk-in booking. */
    public Long getEndMs() {
        return endMs;
    }

    public BookingState getState() {
        return state;
    }

    public long getCreatedMs() {
        return createdMs;
    }

    public Long getDecidedMs() {
        return decidedMs;
    }

    public String getNote() {
        return note;
    }

    /** Display time of the original reservation; null when the source had none. */
    public String getRecordedAt() {
        return recordedAt;
    }

    public boolean isActive() {
        return state.isActive();
    }

    void setId(long id) {
        this.id = id;
    }

    void setTimes(long startMs, long endMs) {
        if (endMs <= startMs) {
            throw new IllegalArgumentException("The end of a booking must be after its start.");
        }
        this.startMs = startMs;
        this.endMs = endMs;
    }

    void setEndMs(long endMs) {
        this.endMs = endMs;
    }

    void moveTo(String newLabId, int newSeatNumber) {
        this.labId = newLabId;
        this.seatNumber = newSeatNumber;
    }

    void setState(BookingState state, Long decidedMs) {
        this.state = state;
        this.decidedMs = decidedMs;
    }

    void setNote(String note) {
        this.note = note;
    }

    void setRecordedAt(String recordedAt) {
        this.recordedAt = recordedAt;
    }

    /** True while this booking holds the given seat. */
    public boolean holdsSeat(String labId, int seatNumber) {
        return isActive() && this.labId.equalsIgnoreCase(labId) && this.seatNumber == seatNumber;
    }

    /** True when the two bookings occupy overlapping time on the clock. */
    public boolean overlapsInTime(Booking other) {
        return startMs < effectiveEnd(other) && effectiveEnd(this) > other.startMs;
    }

    private static long effectiveEnd(Booking booking) {
        return booking.endMs == null ? Long.MAX_VALUE : booking.endMs;
    }
}
