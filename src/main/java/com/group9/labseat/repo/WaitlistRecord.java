package com.group9.labseat.repo;

/** One entry of the per-lab waiting queue. */
public record WaitlistRecord(long id, String labId, String studentId, long startMs,
        long endMs, long joinedMs, String status, Long offerUntilMs) {

    public static final String WAITING = "WAITING";
    public static final String OFFERED = "OFFERED";
    public static final String CLAIMED = "CLAIMED";
    public static final String CANCELLED = "CANCELLED";
    public static final String EXPIRED = "EXPIRED";
}
