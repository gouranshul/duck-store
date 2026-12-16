package com.dh.duckstore.warehouse.infra;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Removes Idempotency-Key records older than the retention period (24 hours by default). */
@Component
class IdempotencyPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyPurgeJob.class);

    private final IdempotencyRepository repository;
    private final Duration retention;

    IdempotencyPurgeJob(IdempotencyRepository repository,
                        @Value("${duckstore.idempotency.retention:PT24H}") Duration retention) {
        this.repository = repository;
        this.retention = retention;
    }

    @Scheduled(initialDelayString = "${duckstore.idempotency.purge-interval:PT1H}",
               fixedDelayString = "${duckstore.idempotency.purge-interval:PT1H}")
    void purge() {
        int removed = repository.deleteOlderThan(retention);
        if (removed > 0) {
            log.info("Purged {} idempotency keys older than {}", removed, retention);
        }
    }
}
