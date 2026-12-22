package com.group9.labseat;

/**
 * Configurable booking limits and windows. Every value can be changed by an
 * administrator at runtime and is persisted in the store's config table.
 */
public final class BookingPolicy {

    private int minSlotMinutes = 30;
    private int maxSlotMinutes = 240;
    private int slotStepMinutes = 30;
    private int maxAdvanceDays = 14;
    private int maxUpcomingBookings = 3;
    private int maxHoursPerDay = 6;
    private int checkInGraceMinutes = 15;
    private int lateHoldMinutes = 10;
    private int lateCancelCutoffMinutes = 60;
    private int claimMinutes = 10;
    private int strikeWindowDays = 14;
    private int maxStrikes = 3;

    public int getMinSlotMinutes() {
        return minSlotMinutes;
    }

    public void setMinSlotMinutes(int minSlotMinutes) {
        this.minSlotMinutes = clamp(minSlotMinutes, 5, 720);
    }

    public int getMaxSlotMinutes() {
        return maxSlotMinutes;
    }

    public void setMaxSlotMinutes(int maxSlotMinutes) {
        this.maxSlotMinutes = clamp(maxSlotMinutes, 15, 1440);
    }

    public int getSlotStepMinutes() {
        return slotStepMinutes;
    }

    public void setSlotStepMinutes(int slotStepMinutes) {
        this.slotStepMinutes = clamp(slotStepMinutes, 5, 120);
    }

    public int getMaxAdvanceDays() {
        return maxAdvanceDays;
    }

    public void setMaxAdvanceDays(int maxAdvanceDays) {
        this.maxAdvanceDays = clamp(maxAdvanceDays, 1, 365);
    }

    public int getMaxUpcomingBookings() {
        return maxUpcomingBookings;
    }

    public void setMaxUpcomingBookings(int maxUpcomingBookings) {
        this.maxUpcomingBookings = clamp(maxUpcomingBookings, 1, 10);
    }

    public int getMaxHoursPerDay() {
        return maxHoursPerDay;
    }

    public void setMaxHoursPerDay(int maxHoursPerDay) {
        this.maxHoursPerDay = clamp(maxHoursPerDay, 1, 24);
    }

    public int getCheckInGraceMinutes() {
        return checkInGraceMinutes;
    }

    public void setCheckInGraceMinutes(int checkInGraceMinutes) {
        this.checkInGraceMinutes = clamp(checkInGraceMinutes, 1, 120);
    }

    public int getLateHoldMinutes() {
        return lateHoldMinutes;
    }

    public void setLateHoldMinutes(int lateHoldMinutes) {
        this.lateHoldMinutes = clamp(lateHoldMinutes, 0, 60);
    }

    public int getLateCancelCutoffMinutes() {
        return lateCancelCutoffMinutes;
    }

    public void setLateCancelCutoffMinutes(int lateCancelCutoffMinutes) {
        this.lateCancelCutoffMinutes = clamp(lateCancelCutoffMinutes, 0, 1440);
    }

    public int getClaimMinutes() {
        return claimMinutes;
    }

    public void setClaimMinutes(int claimMinutes) {
        this.claimMinutes = clamp(claimMinutes, 1, 120);
    }

    public int getStrikeWindowDays() {
        return strikeWindowDays;
    }

    public void setStrikeWindowDays(int strikeWindowDays) {
        this.strikeWindowDays = clamp(strikeWindowDays, 1, 365);
    }

    public int getMaxStrikes() {
        return maxStrikes;
    }

    public void setMaxStrikes(int maxStrikes) {
        this.maxStrikes = clamp(maxStrikes, 1, 10);
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }
}
