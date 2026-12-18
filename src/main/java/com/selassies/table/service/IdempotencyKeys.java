package com.selassies.table.service;

import com.selassies.table.config.ReservationRules;
import com.selassies.table.model.IdempotencyRecord;
import com.selassies.table.model.KeyedBooking;
import com.selassies.table.repository.IdempotencyRepository;
import java.time.Clock;
import java.util.Optional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Remembers which booking request each Idempotency-Key created, for as long as a retry of it is
// recognised.
@Component
public class IdempotencyKeys {

    private final IdempotencyRepository records;
    private final ReservationRules rules;
    private final Clock clock;

    public IdempotencyKeys(IdempotencyRepository records, ReservationRules rules, Clock clock) {
        this.records = records;
        this.rules = rules;
        this.clock = clock;
    }

    // A key past its lifetime is ignored at once, even before the cleanup removes it.
    public Optional<IdempotencyRecord> findLive(String key) {
        return records.findByKey(key)
                .filter(seen -> !seen.isExpiredAt(clock.instant(), rules.idempotencyKeyLifetime()));
    }

    public void remember(KeyedBooking keyed, Long bookingRequestId) {
        records.save(new IdempotencyRecord(keyed.key(), keyed.requested(), bookingRequestId,
                clock.instant()));
    }

    // Lookups already ignore expired keys; this only stops them piling up in memory.
    @Scheduled(fixedRateString = "${reservations.idempotency-key-cleanup-rate}")
    public void removeExpired() {
        records.removeExpired(clock.instant(), rules.idempotencyKeyLifetime());
    }
}
