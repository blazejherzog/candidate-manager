package com.candidate_manager.hiring;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.employer.application.EmployerProfileService;
import com.candidate_manager.employer.domain.EmployerDetails;
import com.candidate_manager.hiring.application.HiringRequestChange;
import com.candidate_manager.hiring.application.HiringRequestDetails;
import com.candidate_manager.hiring.application.HiringRequestService;
import com.candidate_manager.shared.config.messaging.outbox.OutboxRelay;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.candidate_manager.messaging.OutboxRelayTestSupport.relayAllPendingEvents;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class HiringRequestConcurrencyIntegrationTest {

    private static final String SESSIONS_WAITING_FOR_LOCK = """
            SELECT COUNT(*) FROM pg_stat_activity
            WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE 'update hiring_request %'
            """;

    @Autowired
    private HiringRequestService hiringRequestService;

    @Autowired
    private EmployerProfileService employerProfileService;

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
    void acceptsEitherPublicationOrChangeOfTheSameDraftVersionButNotBoth() throws Exception {
        UUID recruiterId = UUID.randomUUID();
        employerProfileService.createProfile(recruiterId, recruiterId + "@example.com", "Ewa", "Zielińska");
        employerProfileService.updateProfile(recruiterId,
                new EmployerDetails("Ewa", "Zielińska", null, "Acme", null, null, null), 0);
        UUID skillId = jdbcTemplate.queryForObject("SELECT id FROM skill WHERE esco_uri IS NOT NULL ORDER BY id LIMIT 1", UUID.class);
        HiringRequestDetails draft = hiringRequestService.createDraft(recruiterId, content("Magazynier", skillId));
        CountDownLatch start = new CountDownLatch(1);

        List<Future<Boolean>> outcomes = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            transactionTemplate.executeWithoutResult(transactionHoldingRowLock -> {
                jdbcTemplate.queryForMap("SELECT id FROM hiring_request WHERE id = ? FOR UPDATE", draft.id());
                outcomes.add(executor.submit(succeeded(start, () ->
                        hiringRequestService.publish(recruiterId, draft.id(), draft.version()))));
                outcomes.add(executor.submit(succeeded(start, () ->
                        hiringRequestService.update(recruiterId, draft.id(), content("Magazynier zmianowy", skillId), draft.version()))));
                start.countDown();
                await().atMost(Duration.ofSeconds(10)).until(() ->
                        jdbcTemplate.queryForObject(SESSIONS_WAITING_FOR_LOCK, Integer.class) == 2);
            });
            executor.shutdown();
            assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(List.of(outcomes.get(0).get(), outcomes.get(1).get())).containsExactlyInAnyOrder(true, false);
        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT status, position_name, version FROM hiring_request WHERE id = ?", draft.id());
        assertThat(row.get("version")).isEqualTo(1L);
        assertThat(row.get("status").equals("OPEN") ^ row.get("position_name").equals("Magazynier zmianowy")).isTrue();
    }

    private static HiringRequestChange content(String positionName, UUID skillId) {
        return new HiringRequestChange(positionName, null, Set.of(skillId), List.of(), WorkMode.REMOTE, null, null,
                null, Set.of(), null);
    }

    private static Callable<Boolean> succeeded(CountDownLatch start, Callable<HiringRequestDetails> action) {
        return () -> {
            start.await();
            try {
                action.call();
                return true;
            } catch (ObjectOptimisticLockingFailureException conflict) {
                return false;
            }
        };
    }
}
