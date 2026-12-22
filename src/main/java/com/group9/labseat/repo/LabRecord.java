package com.group9.labseat.repo;

import java.util.List;

/** Persisted view of one lab with its seats, shared by every storage implementation. */
public record LabRecord(String id, String name, String zoneId, List<SeatRecord> seats) {
}
