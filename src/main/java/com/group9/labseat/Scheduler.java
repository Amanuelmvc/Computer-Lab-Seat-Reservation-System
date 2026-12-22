package com.group9.labseat;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Runs the periodic pass that releases no-shows, completes ended slots and
 * hands out waitlist offers. The thread is a daemon, so it never keeps the
 * program alive; tests call {@code processDueEvents()} directly instead.
 */
public final class Scheduler {

    private final ScheduledExecutorService executor;
    private final ScheduledFuture<?> future;

    public Scheduler(ReservationService reservations, long periodSeconds) {
        executor = Executors.newSingleThreadScheduledExecutor(runner -> {
            Thread thread = new Thread(runner, "labseat-scheduler");
            thread.setDaemon(true);
            return thread;
        });
        future = executor.scheduleWithFixedDelay(reservations::processDueEvents,
                periodSeconds, periodSeconds, TimeUnit.SECONDS);
    }

    public void stop() {
        future.cancel(false);
        executor.shutdownNow();
    }
}
