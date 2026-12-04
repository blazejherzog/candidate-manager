package com.candidate_manager.shared.config.messaging.operations.application;

public record DeadLetterQueueSnapshot(String name, String originalQueue, Long messageCount, boolean redeliverable) {
}
