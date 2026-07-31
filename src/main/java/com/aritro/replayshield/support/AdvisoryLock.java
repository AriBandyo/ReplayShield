package com.aritro.replayshield.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AdvisoryLock {

    private final JdbcTemplate jdbcTemplate;

    public AdvisoryLock(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Serializes requests sharing the same idempotency key for the current DB transaction.
     * PostgreSQL releases the lock automatically on commit or rollback.
     */
    public void acquireForIdempotencyKey(String key) {
        jdbcTemplate.query(
                "select pg_advisory_xact_lock(hashtextextended(?, 0))",
                resultSet -> {
                    // The PostgreSQL function returns void; executing the query is the operation.
                },
                key
        );
    }
}
