package com.group9.labseat;

import java.time.ZoneId;
import java.util.List;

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

    /** Booking states, no-show rate and the busiest starting hours. */
    public static String scheduleReportText(ReservationService reservations) {
        StringBuilder text = new StringBuilder("Booking schedule report\n\n");
        List<Booking> bookings = reservations.getBookings();
        int[] stateCounts = new int[BookingState.values().length];
        for (Booking booking : bookings) {
            stateCounts[booking.getState().ordinal()]++;
        }
        for (BookingState state : BookingState.values()) {
            text.append(String.format("%-15s", state)).append(stateCounts[state.ordinal()])
                    .append('\n');
        }
        int completed = stateCounts[BookingState.COMPLETED.ordinal()];
        int noShows = stateCounts[BookingState.NO_SHOW.ordinal()];
        text.append('\n');
        if (completed + noShows == 0) {
            text.append("No-show rate: no completed sessions yet.\n");
        } else {
            text.append("No-show rate: ")
                    .append(Math.round(noShows * 100.0 / (completed + noShows)))
                    .append("% (").append(noShows).append(" no-shows of ")
                    .append(completed + noShows).append(" expected sessions)\n");
        }
        int[] hourCounts = new int[24];
        int[] dayCounts = new int[7];
        for (Booking booking : bookings) {
            Lab lab = reservations.findLab(booking.getLabId());
            ZoneId zone = ZoneId.of(lab == null ? ZoneId.systemDefault().getId()
                    : lab.getZoneId());
            java.time.LocalDateTime start = java.time.LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(booking.getStartMs()), zone);
            hourCounts[start.getHour()]++;
            dayCounts[start.getDayOfWeek().getValue() - 1]++;
        }
        text.append("\nBusiest starting hours (lab local time):\n");
        Integer[] hours = new Integer[24];
        for (int hour = 0; hour < 24; hour++) {
            hours[hour] = hour;
        }
        java.util.Arrays.sort(hours, (a, b) -> hourCounts[b] - hourCounts[a]);
        for (int index = 0; index < 3; index++) {
            int hour = hours[index];
            if (hourCounts[hour] == 0) {
                break;
            }
            text.append(TimeFormat.label(hour * 60)).append(" - ")
                    .append(hourCounts[hour]).append(" booking(s)\n");
        }
        if (bookings.isEmpty()) {
            text.append("No bookings yet.\n");
        }
        text.append("\nBookings by weekday (lab local time):\n");
        String[] dayNames = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday",
                "Saturday", "Sunday"};
        for (int day = 0; day < 7; day++) {
            text.append(String.format("%-10s", dayNames[day])).append(dayCounts[day])
                    .append('\n');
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
