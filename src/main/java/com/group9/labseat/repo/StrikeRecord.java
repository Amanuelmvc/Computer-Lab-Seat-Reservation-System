package com.group9.labseat.repo;

/** One no-show penalty entry for one student. */
public record StrikeRecord(long id, String studentId, long atMs, String reason,
        boolean waived) {
}
