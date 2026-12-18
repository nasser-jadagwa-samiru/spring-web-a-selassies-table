package com.selassies.table.repository;

import com.selassies.table.model.IdempotencyRecord;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

@Repository
public class IdempotencyRepository {

    private final Map<String, IdempotencyRecord> recordsByKey = new ConcurrentHashMap<>();

    public Optional<IdempotencyRecord> findByKey(String key) {
        return Optional.ofNullable(recordsByKey.get(key));
    }

    public void save(IdempotencyRecord idempotencyRecord) {
        recordsByKey.put(idempotencyRecord.key(), idempotencyRecord);
    }

    public void removeExpired(Instant now, Duration lifetime) {
        recordsByKey.values().removeIf(stored -> stored.isExpiredAt(now, lifetime));
    }
}
