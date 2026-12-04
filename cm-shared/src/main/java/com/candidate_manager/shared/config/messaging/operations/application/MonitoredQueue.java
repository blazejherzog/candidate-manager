package com.candidate_manager.shared.config.messaging.operations.application;

import java.util.Optional;

public record MonitoredQueue(String name, Optional<String> originalQueue) {

    public static MonitoredQueue deadLetterQueueOf(String originalQueue, String deadLetterQueue) {
        return new MonitoredQueue(deadLetterQueue, Optional.of(originalQueue));
    }

    public static MonitoredQueue unroutableQueue(String name) {
        return new MonitoredQueue(name, Optional.empty());
    }

    public boolean redeliverable() {
        return originalQueue.isPresent();
    }
}
