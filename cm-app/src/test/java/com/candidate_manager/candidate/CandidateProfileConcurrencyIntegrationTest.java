package com.candidate_manager.candidate;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.candidate.application.CandidateProfile;
import com.candidate_manager.candidate.application.CandidateProfileChange;
import com.candidate_manager.candidate.application.CandidateProfileService;
import com.candidate_manager.candidate.application.ProfileSkill;
import com.candidate_manager.catalog.domain.SearchText;
import com.candidate_manager.shared.config.messaging.outbox.OutboxRelay;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.candidate_manager.messaging.OutboxRelayTestSupport.relayAllPendingEvents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CandidateProfileConcurrencyIntegrationTest {

    private static final int CONCURRENT_UPDATES = 4;
    private static final String SESSIONS_WAITING_FOR_LOCK = """
            SELECT COUNT(*) FROM pg_stat_activity
            WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE 'update candidate %'
            """;
    private static final String SESSIONS_WAITING_TO_INSERT_SKILL = """
            SELECT COUNT(*) FROM pg_stat_activity
            WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE '%INSERT INTO skill %'
              AND query NOT LIKE '%pg_stat_activity%'
            """;

    @Autowired
    private CandidateProfileService candidateProfileService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OutboxRelay outboxRelay;

    @AfterEach
    void relayEventsSoThatOutboxStaysEmpty() {
        relayAllPendingEvents(outboxRelay);
    }

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void acceptsExactlyOneOfConcurrentUpdatesBasedOnSameVersion() throws Exception {
        UUID userId = UUID.randomUUID();
        candidateProfileService.createProfile(userId, userId + "@example.com", "Jan", "Kowalski");
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Optional<String>>> updates = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_UPDATES)) {
            transactionTemplate.executeWithoutResult(transactionHoldingRowLock -> {
                jdbcTemplate.queryForMap("SELECT id FROM candidate WHERE user_id = ? FOR UPDATE", userId);
                for (int updateNumber = 0; updateNumber < CONCURRENT_UPDATES; updateNumber++) {
                    String firstName = "Anna" + updateNumber;
                    updates.add(executor.submit(() -> {
                        start.await();
                        return savedFirstNameUnlessConflict(userId, firstName);
                    }));
                }
                start.countDown();
                await().atMost(Duration.ofSeconds(10)).until(() ->
                        jdbcTemplate.queryForObject(SESSIONS_WAITING_FOR_LOCK, Integer.class) == CONCURRENT_UPDATES);
            });
            executor.shutdown();
            assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }

        List<String> savedFirstNames = new ArrayList<>();
        for (Future<Optional<String>> update : updates) {
            update.get().ifPresent(savedFirstNames::add);
        }
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT first_name, version FROM candidate WHERE user_id = ?", userId);
        assertThat(savedFirstNames).hasSize(1).containsExactly((String) row.get("first_name"));
        assertThat(row.get("version")).isEqualTo(1L);
    }

    @Test
    void reusesCustomSkillCreatedByConcurrentTransaction() throws Exception {
        UUID userId = UUID.randomUUID();
        candidateProfileService.createProfile(userId, userId + "@example.com", "Jan", "Kowalski");
        String customSkill = "Spawanie metodą TIG " + UUID.randomUUID();
        UUID concurrentlyCreatedSkillId = UUID.randomUUID();

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<CandidateProfile> update = transactionTemplate.execute(transactionCreatingSameSkill -> {
                jdbcTemplate.update("""
                        INSERT INTO skill (id, preferred_label, skill_type, custom_search_label, normalization_status)
                        VALUES (?, ?, 'SKILL', ?, 'PENDING')
                        """, concurrentlyCreatedSkillId, customSkill, SearchText.normalize(customSkill));
                Future<CandidateProfile> pendingUpdate = executor.submit(() -> candidateProfileService.updateProfile(userId,
                        new CandidateProfileChange("Jan", "Kowalski", null, null, false, Set.of(), Set.of(),
                                List.of(customSkill.toLowerCase()), null, null, null), 0));
                await().atMost(Duration.ofSeconds(10)).until(() ->
                        jdbcTemplate.queryForObject(SESSIONS_WAITING_TO_INSERT_SKILL, Integer.class) == 1);
                return pendingUpdate;
            });

            assertThat(update.get(10, TimeUnit.SECONDS).skills())
                    .extracting(ProfileSkill::id, ProfileSkill::label)
                    .containsExactly(tuple(concurrentlyCreatedSkillId, customSkill));
        }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM skill WHERE custom_search_label = ?",
                Integer.class, SearchText.normalize(customSkill))).isEqualTo(1);
    }

    private Optional<String> savedFirstNameUnlessConflict(UUID userId, String firstName) {
        try {
            CandidateProfileChange change = new CandidateProfileChange(firstName, "Nowak", null, null, false,
                    Set.of(), Set.of(), List.of(), null, null, null);
            return Optional.of(candidateProfileService.updateProfile(userId, change, 0).firstName());
        } catch (ObjectOptimisticLockingFailureException conflict) {
            return Optional.empty();
        }
    }
}
