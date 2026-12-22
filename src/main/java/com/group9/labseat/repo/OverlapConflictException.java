package com.group9.labseat.repo;

/** Thrown when a booking would overlap an active booking of the same seat or student. */
public class OverlapConflictException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public OverlapConflictException(String message) {
        super(message);
    }
}
