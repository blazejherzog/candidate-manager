package com.candidate_manager.messaging;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.notification.MailpitContainer;
import com.candidate_manager.notification.MailpitContainer.ReceivedMail;
import com.candidate_manager.shared.config.messaging.config.RabbitConfigProperties;
import com.candidate_manager.shared.config.messaging.operations.application.BrokerUnavailableException;
import com.candidate_manager.shared.config.messaging.operations.application.MessagingMonitor;
import com.candidate_manager.shared.config.messaging.operations.application.MonitoredQueues;
import com.candidate_manager.shared.config.messaging.operations.application.OperationsAlert;
import com.candidate_manager.shared.config.messaging.operations.application.OperationsAlertProperties;
import com.candidate_manager.shared.config.messaging.operations.application.OperationsAlerts;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.BrokerQueueInspector;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.OperationsAlertThrottle;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.PendingOutboxRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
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
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MessagingMonitorIntegrationTest {

    private static final String OPERATIONS_ADDRESS = "operations@candidate-manager.localhost";
    private static final String MONITORED_DEAD_LETTER_QUEUE = "cm-hiring.skill-merged.dlq";
    private static final String UNROUTABLE_QUEUE = "cm.unroutable.queue";
    private static final Duration REPEAT_INTERVAL = Duration.ofHours(1);

    @Autowired
    private MessagingMonitor messagingMonitor;

    @Autowired
    private OperationsAlertThrottle operationsAlertThrottle;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MailpitContainer mailpit;

    @Autowired
    private Clock clock;

    @Autowired
    private RabbitConfigProperties rabbitConfigProperties;

    @Autowired
    private BrokerQueueInspector brokerQueueInspector;

    @Autowired
    private PendingOutboxRepository pendingOutboxRepository;

    @Test
    void reportsDeadLetterCountsAsGaugesAndAlertsOncePerQueueWithinTheRepeatInterval() {
        rabbitAdmin.purgeQueue(MONITORED_DEAD_LETTER_QUEUE, false);
        forgetAlert(MONITORED_DEAD_LETTER_QUEUE);
        String subject = OperationsAlert.deadLetters(MONITORED_DEAD_LETTER_QUEUE, 1).subject();
        int alertsBefore = alertMailsWithSubject(subject).size();
        try {
            sendToQueue(MONITORED_DEAD_LETTER_QUEUE);

            messagingMonitor.check();

            assertThat(meterRegistry.get(MessagingMonitor.DEAD_LETTER_GAUGE).tag("queue", MONITORED_DEAD_LETTER_QUEUE)
                    .gauge().value()).isEqualTo(1.0);
            assertThat(meterRegistry.get(MessagingMonitor.UNROUTABLE_GAUGE).gauge().value()).isGreaterThanOrEqualTo(0.0);
            assertThat(meterRegistry.get(MessagingMonitor.OUTBOX_AGE_GAUGE).gauge().value()).isGreaterThanOrEqualTo(0.0);
            await().untilAsserted(() -> assertThat(alertMailsWithSubject(subject)).hasSize(alertsBefore + 1));
            ReceivedMail alert = alertMailsWithSubject(subject).getFirst();
            assertThat(alert.text()).contains(MONITORED_DEAD_LETTER_QUEUE, "wiadomości: 1");
            assertThat(alert.from()).isEqualTo("no-reply@candidate-manager.localhost");

            messagingMonitor.check();

            assertThat(alertMailsWithSubject(subject)).hasSize(alertsBefore + 1);
        } finally {
            rabbitAdmin.purgeQueue(MONITORED_DEAD_LETTER_QUEUE, false);
        }
        messagingMonitor.check();
        assertThat(meterRegistry.get(MessagingMonitor.DEAD_LETTER_GAUGE).tag("queue", MONITORED_DEAD_LETTER_QUEUE)
                .gauge().value()).isZero();
    }

    @Test
    void registersADeadLetterGaugeForEveryConfiguredQueue() {
        messagingMonitor.check();

        List<String> expectedDeadLetterQueues = rabbitConfigProperties.getQueues().stream()
                .map(queue -> queue.getName() + ".dlq")
                .toList();
        assertThat(meterRegistry.get(MessagingMonitor.DEAD_LETTER_GAUGE).gauges())
                .extracting(gauge -> gauge.getId().getTag("queue"))
                .containsExactlyInAnyOrderElementsOf(expectedDeadLetterQueues);
        assertThat(meterRegistry.find(MessagingMonitor.DEAD_LETTER_GAUGE).tag("queue", UNROUTABLE_QUEUE).gauge()).isNull();
    }

    @Test
    void reportsNotANumberForAQueueDeletedInTheBroker() {
        String originalQueue = "test.monitor-original." + UUID.randomUUID();
        String deadLetterQueue = originalQueue + ".dlq";
        rabbitAdmin.declareQueue(new Queue(deadLetterQueue, false, false, true));
        MeterRegistry isolatedRegistry = new SimpleMeterRegistry();
        MessagingMonitor monitor = monitorOf(originalQueue, brokerQueueInspector, isolatedRegistry);
        try {
            monitor.check();
            assertThat(deadLetterGauge(isolatedRegistry, deadLetterQueue)).isZero();

            rabbitAdmin.deleteQueue(deadLetterQueue);
            monitor.check();

            assertThat(deadLetterGauge(isolatedRegistry, deadLetterQueue)).isNaN();
        } finally {
            rabbitAdmin.deleteQueue(deadLetterQueue);
        }
    }

    @Test
    void reportsNotANumberWhenTheBrokerFailsAfterASuccessfulReading() {
        String originalQueue = "test.monitor-original." + UUID.randomUUID();
        String deadLetterQueue = originalQueue + ".dlq";
        BrokerQueueInspector failingInspector = mock(BrokerQueueInspector.class);
        when(failingInspector.messageCount(UNROUTABLE_QUEUE)).thenReturn(OptionalLong.of(0));
        when(failingInspector.messageCount(deadLetterQueue))
                .thenReturn(OptionalLong.of(0))
                .thenThrow(new BrokerUnavailableException(new AmqpConnectException(new ConnectException("refused"))));
        MeterRegistry isolatedRegistry = new SimpleMeterRegistry();
        MessagingMonitor monitor = monitorOf(originalQueue, failingInspector, isolatedRegistry);

        monitor.check();
        assertThat(deadLetterGauge(isolatedRegistry, deadLetterQueue)).isZero();
        assertThat(isolatedRegistry.get(MessagingMonitor.UNROUTABLE_GAUGE).gauge().value()).isZero();
        monitor.check();

        assertThat(deadLetterGauge(isolatedRegistry, deadLetterQueue)).isNaN();
        assertThat(isolatedRegistry.get(MessagingMonitor.UNROUTABLE_GAUGE).gauge().value()).isNaN();
    }

    @Test
    void alertsWhenTheOldestPendingOutboxEventIsOlderThanTheThreshold() {
        forgetAlert(OperationsAlert.OUTBOX_KEY);
        String subject = OperationsAlert.outboxBacklog(Duration.ZERO, Duration.ZERO).subject();
        int alertsBefore = alertMailsWithSubject(subject).size();
        UUID staleEventId = UUID.randomUUID();
        jdbcTemplate.update("""
                        INSERT INTO outbox_event (id, event_type, exchange, routing_key, payload, created_at)
                        VALUES (?, 'StaleTestEvent', 'amq.topic', 'test.stale-outbox', '{}'::jsonb, ?)
                        """,
                staleEventId, Timestamp.from(Instant.now(clock).minus(Duration.ofMinutes(10))));
        try {
            messagingMonitor.check();

            assertThat(meterRegistry.get(MessagingMonitor.OUTBOX_AGE_GAUGE).gauge().value())
                    .isGreaterThanOrEqualTo(Duration.ofMinutes(10).toSeconds());
            await().untilAsserted(() -> assertThat(alertMailsWithSubject(subject)).hasSize(alertsBefore + 1));
            assertThat(alertMailsWithSubject(subject).getFirst().text()).contains("od 10 min", "próg: 5 min");
        } finally {
            jdbcTemplate.update("DELETE FROM outbox_event WHERE id = ?", staleEventId);
        }
    }

    @Test
    void letsExactlyOneOfTwoConcurrentClaimsWinForANewKey() throws Exception {
        String alertKey = "test-" + UUID.randomUUID();
        Instant now = Instant.now(clock);

        List<Boolean> claims = claimConcurrently(alertKey, now);

        assertThat(claims).containsExactlyInAnyOrder(true, false);
        assertThat(lastRaisedAt(alertKey)).isEqualTo(now.truncatedTo(ChronoUnit.MICROS));
    }

    @Test
    void letsExactlyOneOfTwoConcurrentClaimsWinAfterTheRepeatIntervalPassed() throws Exception {
        String alertKey = "test-" + UUID.randomUUID();
        Instant firstRaise = Instant.now(clock).minus(Duration.ofHours(2));
        assertThat(operationsAlertThrottle.claim(alertKey, firstRaise, REPEAT_INTERVAL)).isTrue();
        Instant now = firstRaise.plus(REPEAT_INTERVAL).plusSeconds(1);

        List<Boolean> claims = claimConcurrently(alertKey, now);

        assertThat(claims).containsExactlyInAnyOrder(true, false);
        assertThat(lastRaisedAt(alertKey)).isEqualTo(now.truncatedTo(ChronoUnit.MICROS));
    }

    @Test
    void refusesToRaiseTheSameKeyAgainWithinTheRepeatInterval() {
        String alertKey = "test-" + UUID.randomUUID();
        Instant firstRaise = Instant.now(clock);

        assertThat(operationsAlertThrottle.claim(alertKey, firstRaise, REPEAT_INTERVAL)).isTrue();
        assertThat(operationsAlertThrottle.claim(alertKey, firstRaise.plus(REPEAT_INTERVAL).minusSeconds(1), REPEAT_INTERVAL)).isFalse();
        assertThat(operationsAlertThrottle.claim(alertKey, firstRaise.plus(REPEAT_INTERVAL), REPEAT_INTERVAL)).isTrue();
        assertThat(lastRaisedAt(alertKey)).isEqualTo(firstRaise.plus(REPEAT_INTERVAL).truncatedTo(ChronoUnit.MICROS));
    }

    @Test
    void onlyLogsTheAlertWhenNoRecipientIsConfigured() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        OperationsAlerts alertsWithoutRecipient = alertsSendingThrough(mailSender, "  ");
        OperationsAlert alert = new OperationsAlert("test-" + UUID.randomUUID(), "Temat", "Treść");

        assertThat(alertsWithoutRecipient.raise(alert)).isTrue();
        assertThat(alertsWithoutRecipient.raise(alert)).isFalse();

        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM operations_alert WHERE alert_key = ?",
                Integer.class, alert.key())).isOne();
    }

    @Test
    void doesNotRetryAFailedAlertMail() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));
        OperationsAlerts alerts = alertsSendingThrough(mailSender, OPERATIONS_ADDRESS);
        OperationsAlert alert = new OperationsAlert("test-" + UUID.randomUUID(), "Temat", "Treść");

        assertThat(alerts.raise(alert)).isTrue();
        assertThat(alerts.raise(alert)).isFalse();

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    private MessagingMonitor monitorOf(String originalQueue, BrokerQueueInspector inspector, MeterRegistry registry) {
        RabbitConfigProperties.RabbitQueueDefinition definition = new RabbitConfigProperties.RabbitQueueDefinition();
        definition.setName(originalQueue);
        RabbitConfigProperties properties = new RabbitConfigProperties();
        properties.setQueues(List.of(definition));
        OperationsAlerts alertsWithoutMail = alertsSendingThrough(mock(JavaMailSender.class), "");
        return new MessagingMonitor(new MonitoredQueues(properties), inspector, pendingOutboxRepository, alertsWithoutMail,
                new OperationsAlertProperties("", Duration.ofMinutes(5), REPEAT_INTERVAL), clock, registry);
    }

    private static double deadLetterGauge(MeterRegistry registry, String queue) {
        return registry.get(MessagingMonitor.DEAD_LETTER_GAUGE).tag("queue", queue).gauge().value();
    }

    private OperationsAlerts alertsSendingThrough(JavaMailSender mailSender, String recipient) {
        return new OperationsAlerts(operationsAlertThrottle, mailSender,
                new OperationsAlertProperties(recipient, Duration.ofMinutes(5), REPEAT_INTERVAL),
                "no-reply@candidate-manager.localhost", clock);
    }

    private List<Boolean> claimConcurrently(String alertKey, Instant now) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> claim = () -> {
            start.await();
            return operationsAlertThrottle.claim(alertKey, now, REPEAT_INTERVAL);
        };
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = executor.submit(claim);
            Future<Boolean> second = executor.submit(claim);
            start.countDown();
            return List.of(first.get(), second.get());
        } finally {
            executor.shutdownNow();
        }
    }

    private Instant lastRaisedAt(String alertKey) {
        return jdbcTemplate.queryForObject("SELECT last_raised_at FROM operations_alert WHERE alert_key = ?",
                Timestamp.class, alertKey).toInstant();
    }

    private void forgetAlert(String alertKey) {
        jdbcTemplate.update("DELETE FROM operations_alert WHERE alert_key = ?", alertKey);
    }

    private List<ReceivedMail> alertMailsWithSubject(String subject) {
        return mailpit.mailsTo(OPERATIONS_ADDRESS).stream()
                .filter(mail -> mail.subject().equals(subject))
                .toList();
    }

    private void sendToQueue(String queue) {
        rabbitTemplate.send("", queue, MessageBuilder.withBody("{}".getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(UUID.randomUUID().toString())
                .build());
    }
}
