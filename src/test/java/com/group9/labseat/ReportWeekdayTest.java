package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The schedule report counts bookings per weekday, so administrators can
 * see which days of the week the lab is wanted most.
 */
class ReportWeekdayTest {

    /** 2026-03-02T05:00Z is Monday 08:00 in the default lab zone (Addis Ababa). */
    private static final Instant MONDAY_MORNING = Instant.parse("2026-03-02T05:00:00Z");

    @Test
    void bookingsAreCountedUnderTheirWeekday() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        reservations.bookSlot("L1", 1, "stu1",
                java.time.LocalDateTime.parse("2026-03-02T09:00"),
                java.time.LocalDateTime.parse("2026-03-02T10:00"));
        reservations.bookSlot("L1", 2, "stu1",
                java.time.LocalDateTime.parse("2026-03-02T11:00"),
                java.time.LocalDateTime.parse("2026-03-02T12:00"));
        reservations.bookSlot("L1", 3, "stu2",
                java.time.LocalDateTime.parse("2026-03-04T09:00"),
                java.time.LocalDateTime.parse("2026-03-04T10:00"));

        String report = ReportService.scheduleReportText(reservations);
        assertTrue(report.contains("Bookings by weekday"),
                "the report has a weekday section");
        assertTrue(report.contains("Monday"), "the report lists the weekday names");
        String mondayRow = row(report, "Monday");
        String wednesdayRow = row(report, "Wednesday");
        String fridayRow = row(report, "Friday");
        assertTrue(mondayRow.endsWith("2"), "two Monday bookings are counted");
        assertTrue(wednesdayRow.endsWith("1"), "one Wednesday booking is counted");
        assertTrue(fridayRow.endsWith("0"), "no Friday bookings are counted");
    }

    @Test
    void anEmptyLabReportsZerosForEveryDay() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);
        String report = ReportService.scheduleReportText(reservations);
        for (String day : new String[]{"Monday", "Tuesday", "Wednesday", "Thursday",
                "Friday", "Saturday", "Sunday"}) {
            assertTrue(row(report, day).endsWith("0"),
                    day + " starts with no bookings");
        }
    }

    /** The line of the report that starts with the given day name. */
    private static String row(String report, String dayName) {
        for (String line : report.split("\n")) {
            if (line.startsWith(dayName)) {
                return line.trim();
            }
        }
        return "";
    }
}
