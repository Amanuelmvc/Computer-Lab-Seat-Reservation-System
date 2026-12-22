package com.group9.labseat;

/** Life cycle of one booking. */
public enum BookingState {
    RESERVED,
    CHECKED_IN,
    COMPLETED,
    CANCELLED,
    LATE_CANCELLED,
    ADMIN_CANCELLED,
    NO_SHOW,
    WAITLISTED;

    /** True while the booking holds its seat. */
    public boolean isActive() {
        return this == RESERVED || this == CHECKED_IN;
    }
}
