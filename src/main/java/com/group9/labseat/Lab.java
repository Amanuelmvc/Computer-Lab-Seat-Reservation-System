package com.group9.labseat;


import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Lab {
    private String zoneId = "Africa/Addis_Ababa";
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
}
