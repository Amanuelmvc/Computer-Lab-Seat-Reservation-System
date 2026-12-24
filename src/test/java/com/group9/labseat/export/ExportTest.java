package com.group9.labseat.export;

import com.group9.labseat.Booking;
import com.group9.labseat.ReservationService;
import com.group9.labseat.SteppingClock;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CSV escaping (no formula injection), ICS structure and report empty states. */
class ExportTest {

    private static final Instant START = Instant.parse("2026-03-02T05:00:00Z");

    private static LocalDateTime local(String iso) {
        return LocalDateTime.parse(iso);
    }

    @Test
    void dangerousCellsAreNeutralised() {
        String escaped = CsvExporter.cell("=HYPERLINK(\"http://x\",\"y\")");
        assertTrue(escaped.startsWith("\"'="), escaped);
        assertFalse(escaped.startsWith("\"="), escaped);
        String quoted = CsvExporter.cell("a,b\"c");
        assertEquals("\"a,b\"\"c\"", quoted);
        String dash = CsvExporter.cell("-2+3");
        assertTrue(dash.startsWith("\"'-"), dash);
        String plus = CsvExporter.cell("+SUM(A1)");
        assertTrue(plus.startsWith("\"'+"), plus);
        String at = CsvExporter.cell("@x");
        assertTrue(at.startsWith("\"'@"), at);
        String plain = CsvExporter.cell("plain text");
        assertEquals("\"plain text\"", plain);
    }

    @Test
    void bookingsCsvCarriesEveryBookingWithStates() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        reservations.reserveSeat("L1", 1, "stu1");
        reservations.bookSlot("L1", 2, "stu2",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        String csv = CsvExporter.bookingsCsv(reservations);
        assertTrue(csv.startsWith("booking_id,lab_id,lab_name,seat,student,"));
        assertTrue(csv.contains("start_weekday"), "the header names the weekday column");
        assertTrue(csv.contains("\"Monday\""), "each booking carries its weekday");
        assertTrue(csv.contains("RESERVED"));
        assertTrue(csv.contains("stu1"));
        assertTrue(csv.contains("stu2"));
        assertEquals(2, csv.lines().count() - 1, "header plus two bookings");
    }

    @Test
    void icsFileIsUtcAndWellFormed() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookSlot("L1", 3, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        String ics = IcsExporter.forBooking(booking, reservations.findLab("L1"));
        assertTrue(ics.startsWith("BEGIN:VCALENDAR"));
        assertTrue(ics.contains("DTSTART:20260302T060000Z"), ics);
        assertTrue(ics.contains("DTEND:20260302T070000Z"), ics);
        assertTrue(ics.contains("SUMMARY:Lab seat 3 - Main Lab"));
        assertTrue(ics.contains("DESCRIPTION:") && ics.contains(", Monday"),
                "the calendar description names the weekday");
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"));
    }

    @Test
    void scheduleReportHandlesEmptyAndPopulatedStates() {
        SteppingClock emptyClock = new SteppingClock(START);
        ReservationService empty = new ReservationService(emptyClock);
        empty.addLab("Main Lab", 10);
        String blank = com.group9.labseat.ReportService.scheduleReportText(empty);
        assertTrue(blank.contains("No-show rate: no completed sessions yet."), blank);
        assertTrue(blank.contains("No bookings yet."), blank);

        SteppingClock clock = new SteppingClock(START);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        Booking booked = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        clock.set(Instant.parse("2026-03-02T06:05:00Z"));
        reservations.checkIn(booked.getId(), "stu1");
        clock.set(Instant.parse("2026-03-02T10:05:00Z"));
        reservations.processDueEvents();
        Booking noShow = reservations.bookSlot("L1", 2, "stu2",
                local("2026-03-03T09:00"), local("2026-03-03T10:00"));
        clock.set(Instant.parse("2026-03-03T06:20:00Z"));
        reservations.processDueEvents();
        String report = com.group9.labseat.ReportService.scheduleReportText(reservations);
        assertTrue(report.contains("COMPLETED"), report);
        assertTrue(report.contains("No-show rate: 50%"), report);
        assertTrue(report.contains("Busiest starting hours"), report);
    }
}
