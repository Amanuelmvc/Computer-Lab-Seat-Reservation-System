package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Day-of-week booking: picking "Monday".."Sunday" must resolve to the next
 * real calendar date, computed in the lab's own time zone, so the user never
 * types a year-month-date value.
 */
class NextDayBookingTest {

    /** 2026-03-02T05:00Z is Monday 08:00 in the default lab zone (Addis Ababa). */
    private static final Instant MONDAY_MORNING = Instant.parse("2026-03-02T05:00:00Z");

    private ReservationService serviceOnMonday() {
        ReservationService reservations = new ReservationService(new SteppingClock(MONDAY_MORNING));
        reservations.addLab("Main Lab", 10);
        return reservations;
    }

    @Test
    void pickingTheCurrentWeekdayBooksToday() {
        ReservationService reservations = serviceOnMonday();
        assertEquals(LocalDate.parse("2026-03-02"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.MONDAY));
    }

    @Test
    void laterWeekdaysResolveInsideTheSameWeek() {
        ReservationService reservations = serviceOnMonday();
        assertEquals(LocalDate.parse("2026-03-03"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.TUESDAY));
        assertEquals(LocalDate.parse("2026-03-06"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.FRIDAY));
    }

    @Test
    void theWeekWrapsAroundToNextWeek() {
        ReservationService reservations = serviceOnMonday();
        assertEquals(LocalDate.parse("2026-03-08"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.SUNDAY));
    }

    @Test
    void weekdayNamesInFreeTextAreRecognised() {
        assertEquals(DayOfWeek.MONDAY, ReservationService.parseDayOfWeek("monday"));
        assertEquals(DayOfWeek.MONDAY, ReservationService.parseDayOfWeek("  Mon "));
        assertEquals(DayOfWeek.THURSDAY, ReservationService.parseDayOfWeek("THURS"));
        assertEquals(DayOfWeek.WEDNESDAY, ReservationService.parseDayOfWeek("weds"));
        assertEquals(DayOfWeek.SUNDAY, ReservationService.parseDayOfWeek("sunday"));
        assertNull(ReservationService.parseDayOfWeek("tomorrow"));
        assertNull(ReservationService.parseDayOfWeek(""));
        assertNull(ReservationService.parseDayOfWeek(null));
    }

    @Test
    void everyWeekdayResolvesToItsNextCalendarDate() {
        ReservationService reservations = serviceOnMonday();
        assertEquals(LocalDate.parse("2026-03-02"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.MONDAY));
        assertEquals(LocalDate.parse("2026-03-03"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.TUESDAY));
        assertEquals(LocalDate.parse("2026-03-04"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.WEDNESDAY));
        assertEquals(LocalDate.parse("2026-03-05"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.THURSDAY));
        assertEquals(LocalDate.parse("2026-03-06"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.FRIDAY));
        assertEquals(LocalDate.parse("2026-03-07"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.SATURDAY));
        assertEquals(LocalDate.parse("2026-03-08"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.SUNDAY));
    }

    @Test
    void pickingSundayOnSundayMeansToday() {
        // 2026-03-08T05:00Z is Sunday 08:00 in the default lab zone.
        ReservationService reservations = new ReservationService(
                new SteppingClock(Instant.parse("2026-03-08T05:00:00Z")));
        reservations.addLab("Main Lab", 10);
        assertEquals(LocalDate.parse("2026-03-08"),
                reservations.nextDateForDayOfWeek("L1", DayOfWeek.SUNDAY));
    }

    @Test
    void shortWeekdayAliasesAreAccepted() {
        assertEquals(DayOfWeek.MONDAY, ReservationService.parseDayOfWeek("mo"));
        assertEquals(DayOfWeek.TUESDAY, ReservationService.parseDayOfWeek("tue"));
        assertEquals(DayOfWeek.TUESDAY, ReservationService.parseDayOfWeek("Tu"));
        assertEquals(DayOfWeek.WEDNESDAY, ReservationService.parseDayOfWeek("we"));
        assertEquals(DayOfWeek.THURSDAY, ReservationService.parseDayOfWeek("th"));
        assertEquals(DayOfWeek.FRIDAY, ReservationService.parseDayOfWeek("fri"));
        assertEquals(DayOfWeek.SATURDAY, ReservationService.parseDayOfWeek("sa"));
        assertEquals(DayOfWeek.SUNDAY, ReservationService.parseDayOfWeek("su"));
        assertNull(ReservationService.parseDayOfWeek("   "));
        assertNull(ReservationService.parseDayOfWeek("mondayy"));
    }
}
