package com.group9.labseat;


import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Lab {
    private String zoneId = "Africa/Addis_Ababa";
    private int openMinute = 480;
    private int closeMinute = 1320;
    private String closedDays = "";
    private String holidays = "";
    private final String id;
    private String name;
    private final List<Seat> seats = new ArrayList<>();

    Lab(String id, String name, int seatCount) {
        this.id = id;
        this.name = name;
        for (int number = 1; number <= seatCount; number++) {
            seats.add(new Seat(number));
        }
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    void setName(String name) {
        this.name = name;
    }

    public int getSeatCount() {
        return seats.size();
    }

    public List<Seat> getSeats() {
        return Collections.unmodifiableList(seats);
    }

    void addSeats(int count) {
        int next = seats.size() + 1;
        for (int index = 0; index < count; index++) {
            seats.add(new Seat(next + index));
        }
    }

    boolean lastSeatsFree(int count) {
        for (int index = seats.size() - count; index < seats.size(); index++) {
            if (seats.get(index).isReserved()) {
                return false;
            }
        }
        return true;
    }

    void removeLastSeats(int count) {
        seats.subList(seats.size() - count, seats.size()).clear();
    }

    Seat findSeat(int seatNumber) {
        if (seatNumber < 1 || seatNumber > seats.size()) {
            return null;
        }
        return seats.get(seatNumber - 1);
    }

    /** Time zone used to display and interpret this lab's schedule. */
    public String getZoneId() {
        return zoneId;
    }

    void setZoneId(String zoneId) {
        this.zoneId = zoneId == null || zoneId.isBlank() ? "Africa/Addis_Ababa" : zoneId;
    }

    /** The persisted opening-hours specification of this lab. */
    public com.group9.labseat.repo.LabRecord.ScheduleSpec schedule() {
        return new com.group9.labseat.repo.LabRecord.ScheduleSpec(
                openMinute, closeMinute, closedDays, holidays);
    }

    public int getOpenMinute() {
        return openMinute;
    }

    public int getCloseMinute() {
        return closeMinute;
    }

    public String getClosedDays() {
        return closedDays;
    }

    public String getHolidays() {
        return holidays;
    }

    void setSchedule(int openMinute, int closeMinute, String closedDays, String holidays) {
        this.openMinute = Math.max(0, Math.min(1440, openMinute));
        this.closeMinute = Math.max(0, Math.min(1440, closeMinute));
        this.closedDays = closedDays == null ? "" : closedDays;
        this.holidays = holidays == null ? "" : holidays;
    }

    /** True when the lab lists that weekday as closed (for example a weekend day). */
    public boolean isClosedOn(java.time.DayOfWeek day) {
        return (";" + closedDays.toUpperCase() + ";")
                .contains(";" + day.name() + ";");
    }

    /** True when the given local date is configured as a holiday for this lab. */
    public boolean isHoliday(java.time.LocalDate date) {
        return (";" + holidays + ";").contains(";" + date + ";");
    }

    /** True when the lab is open at that instant, in the lab's own time zone. */
    public boolean isOpenAt(java.time.Instant moment) {
        java.time.ZonedDateTime time = moment.atZone(java.time.ZoneId.of(zoneId));
        if (isClosedOn(time.getDayOfWeek()) || isHoliday(time.toLocalDate())) {
            return false;
        }
        int minute = time.getHour() * 60 + time.getMinute();
        if (closeMinute > openMinute) {
            return minute >= openMinute && minute < closeMinute;
        }
        return minute >= openMinute || minute < closeMinute; // overnight lab
    }

    /** True when the whole window fits into opening hours (15-minute sampling). */
    public boolean windowFitsOpeningHours(java.time.Instant start, java.time.Instant end) {
        java.time.Instant cursor = start;
        while (!cursor.isAfter(end)) {
            if (!isOpenAt(cursor)) {
                return false;
            }
            cursor = cursor.plusSeconds(15 * 60);
        }
        return isOpenAt(end.minusSeconds(1));
    }
}
