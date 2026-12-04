package com.candidate_manager.web;

import com.candidate_manager.shared.config.messaging.operations.application.DeadLetterQueueSnapshot;
import io.swagger.v3.oas.annotations.media.Schema;

public record DeadLetterQueueStatus(
        String name,
        @Schema(types = {"string", "null"}) String originalQueue,
        @Schema(types = {"integer", "null"}, format = "int64") Long messageCount,
        boolean redeliverable) {

    static DeadLetterQueueStatus from(DeadLetterQueueSnapshot snapshot) {
        return new DeadLetterQueueStatus(snapshot.name(), snapshot.originalQueue(), snapshot.messageCount(),
                snapshot.redeliverable());
    }
}
