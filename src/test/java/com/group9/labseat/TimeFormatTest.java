package com.group9.labseat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** The friendly AM/PM time labels and the flexible time parser. */
class TimeFormatTest {

    @Test
    void labelsUseTwelveHourClockWithAmAndPm() {
        assertEquals("12:00 AM", TimeFormat.label(0));
        assertEquals("6:00 AM", TimeFormat.label(6 * 60));
        assertEquals("6:30 AM", TimeFormat.label(6 * 60 + 30));
        assertEquals("12:00 PM", TimeFormat.label(12 * 60));
        assertEquals("12:30 PM", TimeFormat.label(12 * 60 + 30));
        assertEquals("1:30 PM", TimeFormat.label(13 * 60 + 30));
        assertEquals("9:00 PM", TimeFormat.label(21 * 60));
        assertEquals("11:59 PM", TimeFormat.label(23 * 60 + 59));
    }

    @Test
    void parsingAcceptsAmPmSpellings() {
        assertEquals(19 * 60 + 30, TimeFormat.parse("7:30 PM"));
        assertEquals(19 * 60 + 30, TimeFormat.parse("7:30 pm"));
        assertEquals(19 * 60 + 30, TimeFormat.parse("7:30pm"));
        assertEquals(19 * 60 + 30, TimeFormat.parse("  7:30 p.m.  "));
        assertEquals(19 * 60, TimeFormat.parse("7 pm"));
        assertEquals(9 * 60 + 15, TimeFormat.parse("9:15 AM"));
        assertEquals(9 * 60, TimeFormat.parse("9am"));
    }

    @Test
    void midnightAndNoonUseTheTwelveConvention() {
        assertEquals(0, TimeFormat.parse("12:00 AM"));
        assertEquals(12 * 60, TimeFormat.parse("12:00 PM"));
        assertEquals("12:00 AM", TimeFormat.label(TimeFormat.parse("12 AM")));
        assertEquals("12:00 PM", TimeFormat.label(TimeFormat.parse("12 PM")));
    }

    @Test
    void parsingStillAcceptsTwentyFourHourInput() {
        assertEquals(19 * 60 + 30, TimeFormat.parse("19:30"));
        assertEquals(9 * 60, TimeFormat.parse("09:00"));
        assertEquals(0, TimeFormat.parse("0:00"));
        assertEquals(23 * 60 + 59, TimeFormat.parse("23:59"));
    }

    @Test
    void parsingRejectsNonsenseWithAClearMessage() {
        assertBad("25:00");
        assertBad("7:70");
        assertBad("13:30 AM");
        assertBad("12:60 PM");
        assertBad("coffee");
        assertBad("");
        assertBad("7:30:45 PM");
        assertBad("  ");
    }

    private void assertBad(String input) {
        IllegalArgumentException thrown =
                assertThrows(IllegalArgumentException.class, () -> TimeFormat.parse(input));
        assertEquals(true, thrown.getMessage() != null && !thrown.getMessage().isBlank());
    }

    @Test
    void dropdownSlotsRoundTripThroughLabels() {
        for (int minute = 6 * 60; minute <= 22 * 60; minute += 30) {
            assertEquals(minute, TimeFormat.parse(TimeFormat.label(minute)),
                    "label of minute " + minute + " must parse back to itself");
        }
    }

    @Test
    void rangeJoinsTwoLabels() {
        assertEquals("9:00 AM - 10:00 AM", TimeFormat.range(9 * 60, 10 * 60));
        assertEquals("11:30 PM - 12:30 AM", TimeFormat.range(23 * 60 + 30, 30));
    }

    @Test
    void friendlyDateTimeKeepsTheDateAndUsesAmPm() {
        assertEquals("2026-03-02 9:00 AM",
                TimeFormat.friendlyDateTime(java.time.LocalDateTime.parse("2026-03-02T09:00")));
        assertEquals("2026-03-02 2:30 PM",
                TimeFormat.friendlyDateTime(java.time.LocalDateTime.parse("2026-03-02T14:30")));
    }

    @Test
    void friendlyDateSpeaksInWeekdaysAndMonths() {
        assertEquals("Mon, Mar 2",
                TimeFormat.friendlyDate(java.time.LocalDate.parse("2026-03-02")));
        assertEquals("Sun, Mar 8",
                TimeFormat.friendlyDate(java.time.LocalDate.parse("2026-03-08")));
        assertEquals("Wed, Dec 30",
                TimeFormat.friendlyDate(java.time.LocalDate.parse("2026-12-30")));
    }
}
