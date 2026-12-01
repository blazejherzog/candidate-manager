package com.candidate_manager.matching;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.matching.MatchingTestData.ProfileSpec;
import com.candidate_manager.matching.MatchingTestData.RequestSpec;
import com.candidate_manager.matching.application.CandidateMatchService;
import com.candidate_manager.matching.application.MatchingService;
import com.candidate_manager.matching.infrastructure.MatchingLock;
import com.candidate_manager.shared.config.messaging.outbox.OutboxRelay;
import com.candidate_manager.shared.event.CandidateProfileChangedEvent;
import com.candidate_manager.shared.event.HiringRequestCriteria;
import com.candidate_manager.shared.event.HiringRequestPublishedEvent;
import com.candidate_manager.shared.profile.WorkMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.candidate_manager.messaging.OutboxRelayTestSupport.relayAllPendingEvents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MatchingLockIntegrationTest {

    private static final String SESSIONS_WAITING_TO_ANSWER = """
            SELECT COUNT(*) FROM pg_stat_activity
            WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE 'update candidate_match %'
            """;
    private static final String SESSIONS_WAITING_FOR_MATCHING_LOCK = """
            SELECT COUNT(*) FROM pg_stat_activity
            WHERE datname = current_database() AND wait_event_type = 'Lock' AND wait_event = 'advisory'
            """;

    @Autowired
    private MatchingService matchingService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MatchingTestData data;

    @Autowired
    private CandidateMatchService candidateMatchService;

    @Autowired
    private OutboxRelay outboxRelay;

    @AfterEach
    void relayEventsSoThatOutboxStaysEmpty() {
        relayAllPendingEvents(outboxRelay);
    }

    @Test
    void acceptsOnlyOneOfConcurrentAnswersToTheSameProposal() throws Exception {
        List<String> skills = data.uniqueSkills(1);
        UUID candidateUserId = data.candidateWith(ProfileSpec.remoteIn(MatchingTestData.KRAKOW, skills));
        UUID request = data.publishedRequest(data.recruiter(), RequestSpec.remote(skills));
        UUID matchId = jdbcTemplate.queryForObject("SELECT id FROM candidate_match WHERE hiring_request_id = ?", UUID.class, request);
        List<Future<Boolean>> answers = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            transactionTemplate.executeWithoutResult(transactionHoldingRowLock -> {
                jdbcTemplate.queryForMap("SELECT id FROM candidate_match WHERE id = ? FOR UPDATE", matchId);
                for (boolean interested : List.of(true, false)) {
                    answers.add(executor.submit(() -> {
                        try {
                            candidateMatchService.answer(candidateUserId, matchId, interested, 0);
                            return true;
                        } catch (ObjectOptimisticLockingFailureException conflict) {
                            return false;
                        }
                    }));
                }
                await().atMost(Duration.ofSeconds(10)).until(() -> jdbcTemplate.queryForObject(
                        SESSIONS_WAITING_TO_ANSWER, Integer.class) == 2);
            });
        }

        assertThat(List.of(answers.get(0).get(), answers.get(1).get())).containsExactlyInAnyOrder(true, false);
        assertThat(jdbcTemplate.queryForObject("SELECT version FROM candidate_match WHERE id = ?", Long.class, matchId)).isEqualTo(1L);
    }

    @Test
    void matchesCandidateAndRequestArrivingAtTheSameTimeOneAfterAnother() throws Exception {
        UUID skillId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID hiringRequestId = UUID.randomUUID();
        CandidateProfileChangedEvent profile = new CandidateProfileChangedEvent(UUID.randomUUID(), Instant.now(), candidateId,
                1, true, 50.06, 19.94, false, Set.of(WorkMode.REMOTE), Set.of(skillId), null, null, null, UUID.randomUUID(), 3094802L);
        HiringRequestPublishedEvent publication = new HiringRequestPublishedEvent(UUID.randomUUID(), Instant.now(),
                new HiringRequestCriteria(hiringRequestId, UUID.randomUUID(), Set.of(skillId), WorkMode.REMOTE, null, null,
                        null, null, Set.of(), null, Instant.now(), LocalDate.now().plusDays(60), "Magazynier", null, null));
        List<Future<?>> consumers = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            transactionTemplate.executeWithoutResult(transactionHoldingMatchingLock -> {
                jdbcTemplate.queryForList("SELECT pg_advisory_xact_lock(?)", MatchingLock.MATCHING_LOCK_KEY);
                consumers.add(executor.submit(() -> transactionTemplate.executeWithoutResult(
                        consumer -> matchingService.onCandidateProfileChanged(profile))));
                consumers.add(executor.submit(() -> transactionTemplate.executeWithoutResult(
                        consumer -> matchingService.onHiringRequestPublished(publication))));
                await().atMost(Duration.ofSeconds(10)).until(() ->
                        jdbcTemplate.queryForObject(SESSIONS_WAITING_FOR_MATCHING_LOCK, Integer.class) == 2);
            });
            for (Future<?> consumer : consumers) {
                consumer.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM candidate_match WHERE hiring_request_id = ? AND candidate_id = ?",
                Integer.class, hiringRequestId, candidateId)).isEqualTo(1);
    }
}
