package com.candidate_manager.shared.config.messaging.operations.application;

import com.candidate_manager.shared.config.messaging.config.DynamicRabbitConfig;
import com.candidate_manager.shared.config.messaging.config.RabbitConfigProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class MonitoredQueues {

    private final List<MonitoredQueue> queues;

    public MonitoredQueues(RabbitConfigProperties properties) {
        List<MonitoredQueue> configuredQueues = new ArrayList<>();
        properties.getQueues().forEach(queueDefinition -> configuredQueues.add(MonitoredQueue.deadLetterQueueOf(
                queueDefinition.getName(), queueDefinition.getName() + DynamicRabbitConfig.DEAD_LETTER_QUEUE_SUFFIX)));
        configuredQueues.add(MonitoredQueue.unroutableQueue(DynamicRabbitConfig.UNROUTABLE_QUEUE));
        this.queues = List.copyOf(configuredQueues);
    }

    public List<MonitoredQueue> all() {
        return queues;
    }

    public Optional<MonitoredQueue> redeliverable(String deadLetterQueue) {
        return queues.stream()
                .filter(MonitoredQueue::redeliverable)
                .filter(queue -> queue.name().equals(deadLetterQueue))
                .findFirst();
    }
}
