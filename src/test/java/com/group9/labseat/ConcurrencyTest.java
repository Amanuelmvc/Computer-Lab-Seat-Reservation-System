package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Two users racing for one seat must produce exactly one success. */
class ConcurrencyTest {

    @Test
    void exactlyOneThreadWinsTheSameSeat() throws Exception {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> attempts = List.of(
                    () -> reservations.reserveSeat("L1", 5, "stuA"),
                    () -> reservations.reserveSeat("L1", 5, "stuB"));
            int wins = 0;
            for (Future<Boolean> result : pool.invokeAll(attempts)) {
                if (result.get()) {
                    wins++;
                }
            }
            assertEquals(1, wins, "exactly one racer may win the seat");
            assertEquals(1, reservations.getReservedSeatCount("L1"));
        } finally {
            pool.shutdownNow();
        }
    }
}
