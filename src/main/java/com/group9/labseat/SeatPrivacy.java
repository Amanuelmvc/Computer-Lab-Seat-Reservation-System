package com.group9.labseat;

/**
 * Privacy rules for seat owners: students see only the booking status of a
 * seat ("Available" / "Reserved"), while names and IDs are visible to
 * administrators only.
 */
public final class SeatPrivacy {

    private SeatPrivacy() {
    }

    public static String describe(Seat seat, AccountService accounts, boolean viewerIsAdmin) {
        String label = "Seat " + seat.getNumber();
        if (!seat.isReserved()) {
            return label + ": Available";
        }
        if (viewerIsAdmin) {
            User owner = accounts.findById(seat.getStudentId());
            if (owner != null) {
                return label + " is reserved by " + owner.getName()
                        + " (" + owner.getId() + ")";
            }
            return label + " is reserved by an unknown account";
        }
        return label + ": Reserved";
    }
}
