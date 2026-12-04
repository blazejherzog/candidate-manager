package com.candidate_manager.web;

import com.candidate_manager.shared.config.messaging.operations.application.RedeliveryOutcome;

public record RedeliveryResult(String queue, String targetQueue, int movedMessageCount, long remainingMessageCount,
                               boolean stoppedByBrokerFailure) {

    static RedeliveryResult from(RedeliveryOutcome outcome) {
        return new RedeliveryResult(outcome.queue(), outcome.targetQueue(), outcome.movedMessageCount(),
                outcome.remainingMessageCount(), outcome.stoppedByBrokerFailure());
    }
}
