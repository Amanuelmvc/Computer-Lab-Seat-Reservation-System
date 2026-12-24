package com.group9.labseat.export;

import com.group9.labseat.Booking;
import com.group9.labseat.Lab;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Builds an RFC 5545 calendar file (".ics") for one booking, in UTC, so a
 * student can drop the reservation into any calendar program.
 */
public final class IcsExporter {

    private static final DateTimeFormatter UTC =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    private IcsExporter() {
    }

    public static String forBooking(Booking booking, Lab lab) {
        ZoneId zone = ZoneId.of(lab == null ? "UTC" : lab.getZoneId());
        ZonedDateTime start = java.time.Instant.ofEpochMilli(booking.getStartMs())
                .atZone(zone).withZoneSameInstant(ZoneId.of("UTC"));
        ZonedDateTime end = booking.getEndMs() == null
                ? start.plusHours(1)
                : java.time.Instant.ofEpochMilli(booking.getEndMs())
                        .atZone(zone).withZoneSameInstant(ZoneId.of("UTC"));
        String labName = lab == null ? booking.getLabId() : lab.getName();
        java.time.ZonedDateTime startLocal = java.time.Instant.ofEpochMilli(
                booking.getStartMs()).atZone(zone);
        String weekday = startLocal.getDayOfWeek().getDisplayName(
                java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
        String description = "Computer lab seat " + booking.getSeatNumber()
                + " in " + labName + " (" + booking.getLabId() + "), booking "
                + booking.getId() + ", " + weekday;
        return "BEGIN:VCALENDAR\r\n"
                + "VERSION:2.0\r\n"
                + "PRODID:-//Group9//LabSeat//EN\r\n"
                + "BEGIN:VEVENT\r\n"
                + "UID:labseat-booking-" + booking.getId() + "@group9\r\n"
                + "DTSTAMP:" + UTC.format(start) + "\r\n"
                + "DTSTART:" + UTC.format(start) + "\r\n"
                + "DTEND:" + UTC.format(end) + "\r\n"
                + "SUMMARY:Lab seat " + booking.getSeatNumber() + " - " + labName + "\r\n"
                + "DESCRIPTION:" + description + "\r\n"
                + "END:VEVENT\r\n"
                + "END:VCALENDAR\r\n";
    }
}
