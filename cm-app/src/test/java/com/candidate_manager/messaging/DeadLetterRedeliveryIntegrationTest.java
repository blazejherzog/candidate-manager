package com.candidate_manager.messaging;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.shared.config.messaging.config.RabbitConfigProperties;
import com.candidate_manager.shared.config.messaging.operations.application.DeadLetterService;
import com.candidate_manager.shared.config.messaging.operations.application.MonitoredQueues;
import com.candidate_manager.shared.config.messaging.operations.application.QueueMissingInBrokerException;
import com.candidate_manager.shared.config.messaging.operations.application.RedeliveryNotAcceptedException;
import com.candidate_manager.shared.config.messaging.operations.application.RedeliveryOutcome;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.BrokerQueueInspector;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.DeadLetterRedelivery;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.DeadLetterRedelivery.RedeliveryBatch;
import com.candidate_manager.shared.event.CandidateRegisteredEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.RabbitMQContainer;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DeadLetterRedeliveryIntegrationTest {

    private static final String DEAD_LETTERS = "/api/admin/dead-letters";
    private static final String ORIGINAL_QUEUE = "cm-candidate.candidate-registered";
    private static final String DEAD_LETTER_QUEUE = ORIGINAL_QUEUE + ".dlq";
    private static final String UNROUTABLE_QUEUE = "cm.unroutable.queue";
    private static final String PROBLEM_JSON = "application/problem+json";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RabbitConfigProperties rabbitConfigProperties;

    @Autowired
    private RabbitMQContainer rabbitContainer;

    @Autowired
    private MonitoredQueues monitoredQueues;

    @Autowired
    private BrokerQueueInspector brokerQueueInspector;

    @Autowired
    private DeadLetterRedelivery deadLetterRedelivery;

    @Test
    void listsEveryDeadLetterQueueAndTheUnroutableQueueWithTheirCounts() throws Exception {
        rabbitAdmin.purgeQueue(DEAD_LETTER_QUEUE, false);
        deadLetter(newCandidateRegisteredEvent());
        try {
            mockMvc.perform(get(DEAD_LETTERS).with(administrator()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(rabbitConfigProperties.getQueues().size() + 1)))
                    .andExpect(jsonPath("$[?(@.name == '%s')].messageCount".formatted(DEAD_LETTER_QUEUE)).value(1))
                    .andExpect(jsonPath("$[?(@.name == '%s')].redeliverable".formatted(DEAD_LETTER_QUEUE)).value(true))
                    .andExpect(jsonPath("$[?(@.name == '%s')].originalQueue".formatted(DEAD_LETTER_QUEUE)).value(ORIGINAL_QUEUE))
                    .andExpect(jsonPath("$[?(@.name == '%s')].redeliverable".formatted(UNROUTABLE_QUEUE)).value(false))
                    .andExpect(jsonPath("$[?(@.name == '%s')].originalQueue".formatted(UNROUTABLE_QUEUE)).value(contains(nullValue())));
        } finally {
            rabbitAdmin.purgeQueue(DEAD_LETTER_QUEUE, false);
        }
    }

    @Test
    void movesDeadLettersBackToTheOriginalQueueInBatchesWhereTheyAreConsumed() throws Exception {
        rabbitAdmin.purgeQueue(DEAD_LETTER_QUEUE, false);
        List<CandidateRegisteredEvent> events = new ArrayList<>();
        for (int message = 0; message < 3; message++) {
            CandidateRegisteredEvent event = newCandidateRegisteredEvent();
            events.add(event);
            deadLetter(event);
        }
        await().atMost(Duration.ofSeconds(30)).until(() -> messagesHeldByBroker(DEAD_LETTER_QUEUE) == 3);

        mockMvc.perform(post(DEAD_LETTERS + "/" + DEAD_LETTER_QUEUE + "/redelivery").with(administrator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queue").value(DEAD_LETTER_QUEUE))
                .andExpect(jsonPath("$.targetQueue").value(ORIGINAL_QUEUE))
                .andExpect(jsonPath("$.movedMessageCount").value(2))
                .andExpect(jsonPath("$.remainingMessageCount").value(1))
                .andExpect(jsonPath("$.stoppedByBrokerFailure").value(false));
        await().untilAsserted(() -> assertThat(consumedEvents(events)).isEqualTo(2));

        mockMvc.perform(post(DEAD_LETTERS + "/" + DEAD_LETTER_QUEUE + "/redelivery").with(administrator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movedMessageCount").value(1))
                .andExpect(jsonPath("$.remainingMessageCount").value(0));
        await().untilAsserted(() -> assertThat(consumedEvents(events)).isEqualTo(3));
        for (CandidateRegisteredEvent event : events) {
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM candidate WHERE user_id = ?", Integer.class,
                    event.userId())).isOne();
        }

        mockMvc.perform(post(DEAD_LETTERS + "/" + DEAD_LETTER_QUEUE + "/redelivery").with(administrator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movedMessageCount").value(0))
                .andExpect(jsonPath("$.remainingMessageCount").value(0));
        await().atMost(Duration.ofSeconds(30)).until(() -> messagesHeldByBroker(DEAD_LETTER_QUEUE) == 0);
    }

    @Test
    @Timeout(60)
    void leavesTheMessageInTheDeadLetterQueueAndStopsTheBatchWhenTheBrokerReturnsIt() {
        String sourceQueue = rabbitAdmin.declareQueue(new Queue("test.redelivery-source." + UUID.randomUUID(), false, false, true));
        String missingTargetQueue = "test.redelivery-missing-target." + UUID.randomUUID();
        try {
            sendTo(sourceQueue, "first");
            sendTo(sourceQueue, "second");

            RedeliveryBatch batch = deadLetterRedelivery.moveMessages(sourceQueue, missingTargetQueue, 5);

            assertThat(batch.movedMessageCount()).isZero();
            assertThat(batch.stoppedByBrokerFailure()).isTrue();
            await().untilAsserted(() -> assertThat(rabbitAdmin.getQueueInfo(sourceQueue).getMessageCount()).isEqualTo(2));
            Message firstAgain = rabbitTemplate.receive(sourceQueue, 5_000);
            assertThat(firstAgain).isNotNull();
            assertThat(new String(firstAgain.getBody(), StandardCharsets.UTF_8)).isEqualTo("first");
            assertThat(firstAgain.getMessageProperties().isRedelivered()).isTrue();
        } finally {
            rabbitAdmin.deleteQueue(sourceQueue);
        }
    }

    @Test
    void answersServiceUnavailableWhenTheBrokerAcceptedNothingAndReportsAPartialBatch() {
        DeadLetterRedelivery failingRedelivery = mock(DeadLetterRedelivery.class);
        DeadLetterService service = new DeadLetterService(monitoredQueues, brokerQueueInspector, failingRedelivery, 2);

        when(failingRedelivery.moveMessages(DEAD_LETTER_QUEUE, ORIGINAL_QUEUE, 2)).thenReturn(new RedeliveryBatch(0, true));
        assertThatThrownBy(() -> service.redeliver(DEAD_LETTER_QUEUE, "administrator"))
                .isInstanceOfSatisfying(RedeliveryNotAcceptedException.class,
                        failure -> assertThat(failure.getStatusCode().value()).isEqualTo(503));

        when(failingRedelivery.moveMessages(DEAD_LETTER_QUEUE, ORIGINAL_QUEUE, 2)).thenReturn(new RedeliveryBatch(1, true));
        RedeliveryOutcome partial = service.redeliver(DEAD_LETTER_QUEUE, "administrator");
        assertThat(partial.movedMessageCount()).isOne();
        assertThat(partial.stoppedByBrokerFailure()).isTrue();
    }

    @Test
    void answersNotFoundWhenAConfiguredQueueIsMissingInTheBroker() {
        String originalQueue = "test.redelivery-original." + UUID.randomUUID();
        String deadLetterQueue = originalQueue + ".dlq";
        DeadLetterService service = new DeadLetterService(monitoredQueuesOf(originalQueue), brokerQueueInspector,
                deadLetterRedelivery, 2);

        assertThatThrownBy(() -> service.redeliver(deadLetterQueue, "administrator"))
                .isInstanceOfSatisfying(QueueMissingInBrokerException.class, failure -> {
                    assertThat(failure.getStatusCode().value()).isEqualTo(404);
                    assertThat(failure.getBody().getDetail()).startsWith("The dead-letter queue " + deadLetterQueue);
                });

        rabbitAdmin.declareQueue(new Queue(deadLetterQueue, false, false, true));
        try {
            assertThatThrownBy(() -> service.redeliver(deadLetterQueue, "administrator"))
                    .isInstanceOfSatisfying(QueueMissingInBrokerException.class, failure -> {
                        assertThat(failure.getStatusCode().value()).isEqualTo(404);
                        assertThat(failure.getBody().getDetail()).startsWith("The original queue " + originalQueue);
                    });
        } finally {
            rabbitAdmin.deleteQueue(deadLetterQueue);
        }
    }

    @Test
    void answersNotFoundForQueuesThatCannotBeRedelivered() throws Exception {
        for (String queue : List.of("unknown.dlq", UNROUTABLE_QUEUE, ORIGINAL_QUEUE)) {
            mockMvc.perform(post(DEAD_LETTERS + "/" + queue + "/redelivery").with(administrator()))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(404))
                    .andExpect(jsonPath("$.detail").value(not(containsString(queue))));
        }
    }

    @Test
    void allowsOnlyAdministrators() throws Exception {
        mockMvc.perform(get(DEAD_LETTERS).with(recruiter())).andExpect(status().isForbidden());
        mockMvc.perform(post(DEAD_LETTERS + "/" + DEAD_LETTER_QUEUE + "/redelivery").with(recruiter()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(DEAD_LETTERS)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(DEAD_LETTERS + "/" + DEAD_LETTER_QUEUE + "/redelivery")).andExpect(status().isUnauthorized());
    }

    private int consumedEvents(List<CandidateRegisteredEvent> events) {
        return events.stream()
                .mapToInt(event -> jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM processed_event WHERE event_id = ? AND consumer = ?",
                        Integer.class, event.eventId(), ORIGINAL_QUEUE))
                .sum();
    }

    private int messagesHeldByBroker(String queue) {
        JsonNode queueInformation = RestClient.create().get()
                .uri(URI.create(rabbitContainer.getHttpUrl() + "/api/queues/%2F/" + queue))
                .headers(headers -> headers.setBasicAuth(rabbitContainer.getAdminUsername(), rabbitContainer.getAdminPassword()))
                .retrieve()
                .body(JsonNode.class);
        return queueInformation == null ? -1 : queueInformation.path("messages").asInt(-1);
    }

    private static MonitoredQueues monitoredQueuesOf(String originalQueue) {
        RabbitConfigProperties.RabbitQueueDefinition definition = new RabbitConfigProperties.RabbitQueueDefinition();
        definition.setName(originalQueue);
        RabbitConfigProperties properties = new RabbitConfigProperties();
        properties.setQueues(List.of(definition));
        return new MonitoredQueues(properties);
    }

    private void sendTo(String queue, String body) {
        rabbitTemplate.send("", queue, MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
                .setMessageId(UUID.randomUUID().toString())
                .build());
    }

    private CandidateRegisteredEvent newCandidateRegisteredEvent() {
        UUID userId = UUID.randomUUID();
        return new CandidateRegisteredEvent(UUID.randomUUID(), Instant.now(), userId, userId + "@example.com", "Anna", "Nowak");
    }

    private void deadLetter(CandidateRegisteredEvent event) throws Exception {
        rabbitTemplate.send("", DEAD_LETTER_QUEUE, MessageBuilder.withBody(objectMapper.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(event.eventId().toString())
                .build());
    }

    private static RequestPostProcessor administrator() {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static RequestPostProcessor recruiter() {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }
}
