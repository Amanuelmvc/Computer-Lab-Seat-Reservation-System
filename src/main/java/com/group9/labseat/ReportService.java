package com.group9.labseat;

/**
 * Builds the plain-text usage report that the terminal and the desktop
 * front ends both show, so the numbers are computed in exactly one place.
 */
public final class ReportService {

    private ReportService() {
    }

    public static String usageReportText(AccountService accounts, ReservationService reservations) {
        StringBuilder text = new StringBuilder();
        int totalSeats = 0;
        int reservedSeats = 0;
        Lab busiestLab = null;
        for (Lab lab : reservations.getLabs()) {
            int reserved = reservations.getReservedSeatCount(lab.getId());
            totalSeats += lab.getSeatCount();
            reservedSeats += reserved;
            text.append(lab.getName()).append(" (").append(lab.getId()).append("): ")
                    .append(reserved).append(" of ").append(lab.getSeatCount())
                    .append(" seats reserved").append(percent(reserved, lab.getSeatCount()))
                    .append(", ").append(lab.getSeatCount() - reserved)
                    .append(" available.\n");
            if (busiestLab == null
                    || reserved > reservations.getReservedSeatCount(busiestLab.getId())) {
                busiestLab = lab;
            }
        }
        text.append('\n');
        text.append("Labs: ").append(reservations.getLabs().size()).append('\n');
        text.append("Total seats: ").append(totalSeats).append('\n');
        text.append("Reserved seats: ").append(reservedSeats)
                .append(percent(reservedSeats, totalSeats)).append('\n');
        text.append("Available seats: ").append(totalSeats - reservedSeats).append('\n');
        if (reservedSeats == 0) {
            text.append("No seats are reserved yet.\n");
        } else {
            text.append("Busiest lab: ").append(busiestLab.getName()).append(" (")
                    .append(busiestLab.getId()).append(").\n");
        }
        int activeStudents = 0;
        int inactiveStudents = 0;
        for (User user : accounts.getUsers()) {
            if (user instanceof Student) {
                if (user.isActive()) {
                    activeStudents++;
                } else {
                    inactiveStudents++;
                }
            }
        }
        text.append("Student accounts: ").append(activeStudents).append(" active, ")
                .append(inactiveStudents).append(" inactive\n");
        text.append("Student reservations:\n");
        for (User user : accounts.getUsers()) {
            if (user instanceof Student) {
                text.append(user.getName()).append(" (").append(user.getId()).append(")")
                        .append(user.isActive() ? "" : " [inactive]").append(": ")
                        .append(reservations.getReservationCount(user.getId())).append('\n');
            }
        }
        return text.toString();
    }

    static String percent(int reserved, int totalSeats) {
        if (totalSeats == 0) {
            return " (0% occupied)";
        }
        return " (" + Math.round(reserved * 100.0 / totalSeats) + "% occupied)";
    }
}
