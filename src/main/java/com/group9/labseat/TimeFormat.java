package com.group9.labseat;

/**
 * Converts between 24-hour minute-of-day values and friendly 12-hour
 * AM/PM text, so users can read and type times like "9:30 AM" and "2:00 PM"
 * while the program keeps working with plain minutes internally.
 */
public final class TimeFormat {

    private TimeFormat() {
    }

    /** Friendly label for a minute of the day, for example "9:30 AM" or "2:00 PM". */
    public static String label(int minuteOfDay) {
        int normalized = ((minuteOfDay % (24 * 60)) + 24 * 60) % (24 * 60);
        int hour24 = normalized / 60;
        int minute = normalized % 60;
        boolean afternoon = hour24 >= 12;
        int hour12 = hour24 % 12;
        if (hour12 == 0) {
            hour12 = 12;
        }
        return hour12 + ":" + (minute < 10 ? "0" : "") + minute + (afternoon ? " PM" : " AM");
    }

    /** Booking window text, for example "9:00 AM - 10:00 AM". */
    public static String range(int startMinute, int endMinute) {
        return label(startMinute) + " - " + label(endMinute);
    }

    /** A weekday with a short date, for example "Mon, Dec 29". */
    public static String friendlyDate(java.time.LocalDate date) {
        return date.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT,
                java.util.Locale.ENGLISH) + ", "
                + date.getMonth().getDisplayName(java.time.format.TextStyle.SHORT,
                        java.util.Locale.ENGLISH) + " " + date.getDayOfMonth();
    }

    /** A date plus a friendly time, for example "2026-12-24 2:00 PM". */
    public static String friendlyDateTime(java.time.LocalDateTime dateTime) {
        return dateTime.toLocalDate() + " "
                + label(dateTime.getHour() * 60 + dateTime.getMinute());
    }

    /**
     * Reads a time written with AM/PM ("7:30 PM", "7:30pm", "7 pm", "12:00 AM",
     * "7:30 p.m.") or as a 24-hour clock ("19:30", "09:00") and returns the
     * minute of the day. Anything else is rejected with a clear message.
     */
    public static int parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException(
                    "Write the time like 7:30 PM, or 19:30 for 24-hour.");
        }
        String value = text.trim().toLowerCase();
        boolean morning = false;
        boolean afternoon = false;
        if (value.endsWith("a.m.")) {
            morning = true;
            value = value.substring(0, value.length() - 4).trim();
        } else if (value.endsWith("p.m.")) {
            afternoon = true;
            value = value.substring(0, value.length() - 4).trim();
        } else if (value.endsWith("am")) {
            morning = true;
            value = value.substring(0, value.length() - 2).trim();
        } else if (value.endsWith("pm")) {
            afternoon = true;
            value = value.substring(0, value.length() - 2).trim();
        }
        String[] parts = value.split(":");
        if (parts.length > 2) {
            throw new IllegalArgumentException(
                    "Write the time like 7:30 PM, or 19:30 for 24-hour.");
        }
        int hour;
        int minute;
        try {
            hour = Integer.parseInt(parts[0].trim());
            minute = parts.length == 2 ? Integer.parseInt(parts[1].trim()) : 0;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(
                    "Write the time like 7:30 PM, or 19:30 for 24-hour.");
        }
        if (morning || afternoon) {
            if (hour < 1 || hour > 12) {
                throw new IllegalArgumentException(
                        "With AM/PM the hour runs 1 to 12, for example 7:30 PM.");
            }
            if (minute < 0 || minute > 59) {
                throw new IllegalArgumentException("Minutes run 0 to 59.");
            }
            int base = hour % 12 * 60 + minute;
            return afternoon ? base + 12 * 60 : base;
        }
        if (hour < 0 || hour > 23) {
            throw new IllegalArgumentException(
                    "Without AM/PM the hour runs 0 to 23 (24-hour clock);"
                            + " or write the time like 7:30 PM.");
        }
        if (minute < 0 || minute > 59) {
            throw new IllegalArgumentException("Minutes run 0 to 59.");
        }
        return hour * 60 + minute;
    }
}
