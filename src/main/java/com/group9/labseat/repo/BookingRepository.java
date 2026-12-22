package com.group9.labseat.repo;

import java.util.List;

/**
 * Storage seam for bookings. Insert and update run inside one transaction and
 * are protected by database triggers, so two writers can never create
 * overlapping active bookings for the same seat or the same student.
 */
public interface BookingRepository {

    BookingRecord insert(BookingRecord booking) throws Exception;

    void update(BookingRecord booking) throws Exception;

    List<BookingRecord> findAllBookings() throws Exception;

    void deleteForLab(String labId) throws Exception;
}
