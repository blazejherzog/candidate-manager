package com.candidate_manager.shared.config.messaging.operations.application;

public record RedeliveryOutcome(String queue, String targetQueue, int movedMessageCount, long remainingMessageCount,
                                boolean stoppedByBrokerFailure) {
}
