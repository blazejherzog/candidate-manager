package com.candidate_manager.matching.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class MatchingLock {

    public static final long MATCHING_LOCK_KEY = 4_237_001L;

    private final JdbcTemplate jdbcTemplate;

    @Transactional(propagation = Propagation.MANDATORY)
    public void acquireForCurrentTransaction() {
        jdbcTemplate.queryForList("SELECT pg_advisory_xact_lock(?)", MATCHING_LOCK_KEY);
    }
}
