package com.candidate_manager.shared.config.messaging.operations.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class DeadLetterQueueNotFoundException extends ErrorResponseException {

    private static final String DETAIL = "No configured dead-letter queue with this name accepts redelivery";

    public DeadLetterQueueNotFoundException() {
        super(HttpStatus.NOT_FOUND, ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, DETAIL), null);
    }
}
