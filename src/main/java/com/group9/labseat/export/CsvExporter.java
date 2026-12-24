package com.group9.labseat.export;

import com.group9.labseat.Booking;
import com.group9.labseat.ReservationService;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Builds CSV text for spreadsheets. Cells are escaped so a name like
 * {@code =HYPERLINK(...)} or {@code -2+3} can never execute as a formula in
 * Excel, and every field is quoted following the CSV rules.
 */
public final class CsvExporter {

    private CsvExporter() {
    }

    public static String bookingsCsv(ReservationService reservations) {
        StringBuilder csv = new StringBuilder();
        csv.append("booking_id,lab_id,lab_name,seat,student,start_local,start_weekday,"
                + "end_local,state,created_local,note\n");
        for (Booking booking : reservations.getBookings()) {
            var lab = reservations.findLab(booking.getLabId());
            ZoneId zone = ZoneId.of(lab == null
                    ? ZoneId.systemDefault().getId() : lab.getZoneId());
            String labName = lab == null ? booking.getLabId() : lab.getName();
            LocalDateTime start = LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(booking.getStartMs()), zone).withNano(0);
            String end = booking.getEndMs() == null ? "until cancelled"
                    : String.valueOf(LocalDateTime.ofInstant(
                            java.time.Instant.ofEpochMilli(booking.getEndMs()), zone)
                            .withNano(0));
            LocalDateTime created = LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(booking.getCreatedMs()), zone).withNano(0);
            csv.append(booking.getId()).append(',')
                    .append(cell(booking.getLabId())).append(',')
                    .append(cell(labName)).append(',')
                    .append(booking.getSeatNumber()).append(',')
                    .append(cell(booking.getStudentId())).append(',')
                    .append(cell(String.valueOf(start))).append(',')
                    .append(cell(start.getDayOfWeek().getDisplayName(
                            java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)))
                    .append(',')
                    .append(cell(end)).append(',')
                    .append(booking.getState()).append(',')
                    .append(cell(String.valueOf(created))).append(',')
                    .append(cell(booking.getNote() == null ? "" : booking.getNote()))
                    .append('\n');
        }
        return csv.toString();
    }

    static String cell(String value) {
        String safe = value;
        if (safe.startsWith("=") || safe.startsWith("+") || safe.startsWith("-")
                || safe.startsWith("@")) {
            safe = "'" + safe;
        }
        return '"' + safe.replace("\"", "\"\"") + '"';
    }
}
