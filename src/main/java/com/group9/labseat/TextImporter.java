package com.group9.labseat;

import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.LabRecord;
import com.group9.labseat.repo.SeatRecord;
import com.group9.labseat.repo.UserRecord;
import com.group9.labseat.store.EmbeddedStore;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * One-time migration of a legacy text data file (versions 2 to 5) into the
 * embedded store. The whole file is parsed and validated in memory first, so
 * a corrupted file changes nothing; bookings of inactive students are
 * reconciled (dropped) with a note, and every accepted row is then written
 * in one atomic step. The source file is only ever read.
 */
public final class TextImporter {

    private TextImporter() {
    }

    public static void importInto(EmbeddedStore store, Path textFile) throws Exception {
        // 1. Parse and validate everything in memory; a corrupt file throws here.
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        new DataStore(textFile).load(accounts, reservations);

        // 2. Reconcile: bookings of inactive or unknown students are dropped.
        for (Lab lab : reservations.getLabs()) {
            for (Seat seat : lab.getSeats()) {
                if (!seat.isReserved()) {
                    continue;
                }
                User owner = accounts.findById(seat.getStudentId());
                if (!(owner instanceof Student) || !owner.isActive()) {
                    reservations.cancelAnyReservation(lab.getId(), seat.getNumber());
                }
            }
        }

        // 3. Everything validated: replace the store content in one transaction.
        List<UserRecord> users = new ArrayList<>();
        for (User user : accounts.getUsers()) {
            users.add(new UserRecord(user.getRole(), user.getId(), user.getName(),
                    user.getCredentialHash(), user.isActive(), user.isMustChangePassword(),
                    user.getRecoveryCodeHashes()));
        }
        List<LabRecord> labs = new ArrayList<>();
        List<BookingRecord> bookings = new ArrayList<>();
        for (Lab lab : reservations.getLabs()) {
            List<SeatRecord> seats = new ArrayList<>();
            for (Seat seat : lab.getSeats()) {
                seats.add(new SeatRecord(seat.getNumber(), seat.isUnderMaintenance()
                        ? SeatRecord.MAINTENANCE : SeatRecord.AVAILABLE));
                if (seat.isReserved()) {
                    long created = parseTimestamp(seat.getReservedAt());
                    bookings.add(new BookingRecord(0, lab.getId(), seat.getNumber(),
                            seat.getStudentId(), created, null, BookingState.RESERVED.name(),
                            created, null, "imported from text data file",
                            seat.getReservedAt()));
                }
            }
            labs.add(new LabRecord(lab.getId(), lab.getName(), lab.getZoneId(), seats));
        }
        store.importSnapshot(users, labs, bookings);
    }

    private static long parseTimestamp(String value) {
        if (value == null || value.isEmpty()) {
            return System.currentTimeMillis();
        }
        try {
            return LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant()
                    .toEpochMilli();
        } catch (DateTimeParseException exception) {
            return System.currentTimeMillis();
        }
    }
}
