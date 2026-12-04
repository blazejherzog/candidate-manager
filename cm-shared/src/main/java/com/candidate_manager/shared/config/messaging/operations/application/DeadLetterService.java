package com.candidate_manager.shared.config.messaging.operations.application;

import com.candidate_manager.shared.config.messaging.operations.infrastructure.BrokerQueueInspector;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.DeadLetterRedelivery;
import com.candidate_manager.shared.config.messaging.operations.infrastructure.DeadLetterRedelivery.RedeliveryBatch;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.OptionalLong;

@Slf4j
@Service
public class DeadLetterService {

    private final MonitoredQueues monitoredQueues;
    private final BrokerQueueInspector brokerQueueInspector;
    private final DeadLetterRedelivery deadLetterRedelivery;
    private final int batchSize;

    public DeadLetterService(MonitoredQueues monitoredQueues, BrokerQueueInspector brokerQueueInspector,
                             DeadLetterRedelivery deadLetterRedelivery,
                             @Value("${messaging.redelivery.batch-size}") int batchSize) {
        this.monitoredQueues = monitoredQueues;
        this.brokerQueueInspector = brokerQueueInspector;
        this.deadLetterRedelivery = deadLetterRedelivery;
        this.batchSize = batchSize;
    }

    public List<DeadLetterQueueSnapshot> list() {
        return monitoredQueues.all().stream()
                .map(queue -> new DeadLetterQueueSnapshot(queue.name(), queue.originalQueue().orElse(null),
                        boxed(brokerQueueInspector.messageCount(queue.name())), queue.redeliverable()))
                .toList();
    }

    public RedeliveryOutcome redeliver(String deadLetterQueue, String administrator) {
        MonitoredQueue queue = monitoredQueues.redeliverable(deadLetterQueue)
                .orElseThrow(DeadLetterQueueNotFoundException::new);
        String targetQueue = queue.originalQueue().orElseThrow();
        if (brokerQueueInspector.messageCount(queue.name()).isEmpty()) {
            throw QueueMissingInBrokerException.deadLetterQueue(queue.name());
        }
        if (brokerQueueInspector.messageCount(targetQueue).isEmpty()) {
            throw QueueMissingInBrokerException.originalQueue(targetQueue);
        }
        RedeliveryBatch batch = deadLetterRedelivery.moveMessages(queue.name(), targetQueue, batchSize);
        if (batch.stoppedByBrokerFailure() && batch.movedMessageCount() == 0) {
            throw new RedeliveryNotAcceptedException();
        }
        long remaining = brokerQueueInspector.messageCount(queue.name()).orElse(0);
        log.info("Administrator {} redelivered {} messages from {} to {}, {} remaining{}", administrator,
                batch.movedMessageCount(), queue.name(), targetQueue, remaining,
                batch.stoppedByBrokerFailure() ? ", stopped by a broker failure" : "");
        return new RedeliveryOutcome(queue.name(), targetQueue, batch.movedMessageCount(), remaining,
                batch.stoppedByBrokerFailure());
    }

    private static Long boxed(OptionalLong messageCount) {
        return messageCount.isPresent() ? messageCount.getAsLong() : null;
    }
}
