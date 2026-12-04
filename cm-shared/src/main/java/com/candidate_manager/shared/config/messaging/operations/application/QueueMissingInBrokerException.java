package com.candidate_manager.shared.config.messaging.operations.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class QueueMissingInBrokerException extends ErrorResponseException {

    private static final String DEAD_LETTER_QUEUE_DETAIL = "The dead-letter queue %s does not exist in the broker";
    private static final String ORIGINAL_QUEUE_DETAIL =
            "The original queue %s does not exist in the broker; the application declares it again on its next broker connection";

    private QueueMissingInBrokerException(String detail) {
        super(HttpStatus.NOT_FOUND, ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, detail), null);
    }

    public static QueueMissingInBrokerException deadLetterQueue(String queue) {
        return new QueueMissingInBrokerException(DEAD_LETTER_QUEUE_DETAIL.formatted(queue));
    }

    public static QueueMissingInBrokerException originalQueue(String queue) {
        return new QueueMissingInBrokerException(ORIGINAL_QUEUE_DETAIL.formatted(queue));
    }
}
