package com.group9.labseat;


import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

public class Seat {
    private final int number;
    private String studentId;
    private String reservedAt;
    private boolean maintenance;

    public Seat(int number) {
        this.number = number;
    }

    public int getNumber() {
        return number;
    }

    public String getReservedAt() {
        return reservedAt;
    }

    void setReservedAt(String value) {
        if (value == null || value.isEmpty()) {
            reservedAt = null;
            return;
        }
        try {
            LocalDateTime.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid reservation time.");
        }
        reservedAt = value;
    }

    public String getStudentId() {
        return studentId;
    }

    public boolean isReserved() {
        return studentId != null;
    }

    public boolean isUnderMaintenance() {
        return maintenance;
    }

    void setMaintenance(boolean maintenance) {
        this.maintenance = maintenance;
    }

    /** Replaces the derived cache (owner and time) from the active booking. */
    void syncCache(String ownerId, String reservedAt) {
        this.studentId = ownerId;
        this.reservedAt = reservedAt;
    }

    void clearCache() {
        this.studentId = null;
        this.reservedAt = null;
    }
}