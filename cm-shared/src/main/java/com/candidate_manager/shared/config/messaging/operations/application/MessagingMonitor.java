package com.candidate_manager.shared.config.messaging.operations.application;

import com.candidate_manager.shared.config.messaging.operations.infrastructure.BrokerQueueInspector;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.PendingOutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.BaseUnits;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class MessagingMonitor {

    public static final String DEAD_LETTER_GAUGE = "messaging.dead.letter.messages";
    public static final String UNROUTABLE_GAUGE = "messaging.unroutable.messages";
    public static final String OUTBOX_AGE_GAUGE = "messaging.outbox.oldest.pending.age";
    private static final String QUEUE_TAG = "queue";
    private static final String SECONDS_UNIT = "seconds";

    private final MonitoredQueues monitoredQueues;
    private final BrokerQueueInspector brokerQueueInspector;
    private final PendingOutboxRepository pendingOutboxRepository;
    private final OperationsAlerts operationsAlerts;
    private final OperationsAlertProperties alertProperties;
    private final Clock clock;
    private final Map<String, Double> messageCounts = new ConcurrentHashMap<>();
    private volatile double oldestPendingOutboxAgeSeconds = Double.NaN;

    public MessagingMonitor(MonitoredQueues monitoredQueues, BrokerQueueInspector brokerQueueInspector,
                            PendingOutboxRepository pendingOutboxRepository, OperationsAlerts operationsAlerts,
                            OperationsAlertProperties alertProperties, Clock clock, MeterRegistry meterRegistry) {
        this.monitoredQueues = monitoredQueues;
        this.brokerQueueInspector = brokerQueueInspector;
        this.pendingOutboxRepository = pendingOutboxRepository;
        this.operationsAlerts = operationsAlerts;
        this.alertProperties = alertProperties;
        this.clock = clock;
        registerGauges(meterRegistry);
    }

    public void check() {
        checkQueues();
        checkOutbox();
    }

    private void registerGauges(MeterRegistry meterRegistry) {
        for (MonitoredQueue queue : monitoredQueues.all()) {
            String queueName = queue.name();
            if (queue.redeliverable()) {
                Gauge.builder(DEAD_LETTER_GAUGE, messageCounts, counts -> counts.getOrDefault(queueName, Double.NaN))
                        .tag(QUEUE_TAG, queueName)
                        .description("Messages waiting in a dead-letter queue")
                        .baseUnit(BaseUnits.MESSAGES)
                        .register(meterRegistry);
            } else {
                Gauge.builder(UNROUTABLE_GAUGE, messageCounts, counts -> counts.getOrDefault(queueName, Double.NaN))
                        .description("Messages that matched no binding")
                        .baseUnit(BaseUnits.MESSAGES)
                        .register(meterRegistry);
            }
        }
        Gauge.builder(OUTBOX_AGE_GAUGE, this, monitor -> monitor.oldestPendingOutboxAgeSeconds)
                .description("Age of the oldest outbox event not yet sent to the broker")
                .baseUnit(SECONDS_UNIT)
                .register(meterRegistry);
    }

    private void checkQueues() {
        try {
            for (MonitoredQueue queue : monitoredQueues.all()) {
                checkQueue(queue);
            }
        } catch (BrokerUnavailableException brokerFailure) {
            log.warn("Cannot read dead-letter queues, the broker is unavailable: {}", brokerFailure.getCause().getMessage());
            messageCounts.clear();
        }
    }

    private void checkQueue(MonitoredQueue queue) {
        OptionalLong messageCount = brokerQueueInspector.messageCount(queue.name());
        if (messageCount.isEmpty()) {
            log.warn("Monitored queue {} does not exist in the broker", queue.name());
            messageCounts.remove(queue.name());
            return;
        }
        long count = messageCount.getAsLong();
        messageCounts.put(queue.name(), (double) count);
        if (count > 0) {
            raise(queue.redeliverable()
                    ? OperationsAlert.deadLetters(queue.name(), count)
                    : OperationsAlert.unroutableMessages(queue.name(), count));
        }
    }

    private void checkOutbox() {
        Optional<Instant> oldestPendingCreatedAt;
        try {
            oldestPendingCreatedAt = pendingOutboxRepository.oldestPendingCreatedAt();
        } catch (DataAccessException databaseFailure) {
            log.warn("Cannot read the outbox backlog: {}", databaseFailure.getMessage());
            oldestPendingOutboxAgeSeconds = Double.NaN;
            return;
        }
        Duration oldestPendingAge = oldestPendingCreatedAt
                .map(createdAt -> Duration.between(createdAt, Instant.now(clock)))
                .filter(age -> !age.isNegative())
                .orElse(Duration.ZERO);
        oldestPendingOutboxAgeSeconds = oldestPendingAge.toMillis() / 1000.0;
        if (oldestPendingAge.compareTo(alertProperties.outboxAgeThreshold()) > 0) {
            raise(OperationsAlert.outboxBacklog(oldestPendingAge, alertProperties.outboxAgeThreshold()));
        }
    }

    private void raise(OperationsAlert alert) {
        try {
            operationsAlerts.raise(alert);
        } catch (DataAccessException databaseFailure) {
            log.warn("Cannot record operations alert {}: {}", alert.key(), databaseFailure.getMessage());
        }
    }
}
