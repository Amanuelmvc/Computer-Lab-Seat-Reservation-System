package com.group9.labseat;

/**
 * The one startup routine shared by every front end: a fresh data store
 * starts with a default lab so the program is usable immediately.
 */
public final class Bootstrap {

    private Bootstrap() {
    }

    public interface IoTask {
        void run() throws java.io.IOException;
    }

    public static void ensureDefaultLab(AccountService accounts, ReservationService reservations,
            IoTask onSave) throws java.io.IOException {
        if (reservations.getLabs().isEmpty()) {
            reservations.addLab("Main Lab", 10);
            if (accounts.hasAdmin()) {
                onSave.run();
            }
        }
    }
}
