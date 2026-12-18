package com.selassies.table.service;

import org.springframework.stereotype.Component;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

// One lock for every reservation write. A create, an update and a cancel each change which
// slots are free, and a booking request must look up its key and create in one step, so none of
// these may interleave. The lock is reentrant: a booking request holds it while it calls
// BookingService, which takes it again.
@Component
public class ReservationWriteLock {

    private final ReentrantLock lock = new ReentrantLock();

    public void execute(Runnable write) {
        run(() -> {
            write.run();
            return null;
        });
    }

    public <T> T run(Supplier<T> write) {
        lock.lock();
        try {
            return write.get();
        } finally {
            lock.unlock();
        }
    }
}
