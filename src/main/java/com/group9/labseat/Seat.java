package com.group9.labseat;


import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

public class Seat {
    private final int number;
    private String studentId;
    private String reservedAt;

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

    boolean reserve(String studentId) {
        if (isReserved() || studentId == null || studentId.trim().isEmpty()) {
            return false;
        }
        this.studentId = studentId.trim();
        reservedAt = LocalDateTime.now().withNano(0).toString();
        return true;
    }

    boolean cancelReservation(String studentId) {
        if (!isReserved() || !this.studentId.equalsIgnoreCase(studentId)) {
            return false;
        }
        this.studentId = null;
        reservedAt = null;
        return true;
    }

    boolean cancelReservation() {
        if (!isReserved()) {
            return false;
        }
        studentId = null;
        reservedAt = null;
        return true;
    }
}