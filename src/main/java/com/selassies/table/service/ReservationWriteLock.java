package com.selassies.table.service;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

// One lock for every reservation write and every table change. A create, an update and a cancel
// each change which slots are free, a table change can strand bookings, and a booking request
// must look up its key and create in one step, so none of these may interleave. The lock is
// reentrant: a booking request holds it while it calls BookingService, which takes it again.
@Component
public class ReservationWriteLock {

    private final ReentrantLock lock = new ReentrantLock();

    public void execute(Runnable write) {
        call(() -> {
            write.run();
            return null;
        });
    }

    public <T> T call(Supplier<T> write) {
        lock.lock();
        try {
            return write.get();
        } finally {
            lock.unlock();
        }
    }
}
