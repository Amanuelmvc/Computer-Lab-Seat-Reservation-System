package com.group9.labseat.repo;

/** Persisted view of one seat inside a lab. */
public record SeatRecord(int number, String status) {

    public static final String AVAILABLE = "AVAILABLE";
    public static final String MAINTENANCE = "MAINTENANCE";
}
