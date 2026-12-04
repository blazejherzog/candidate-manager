package com.candidate_manager.shared.config.messaging.operations.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class RedeliveryNotAcceptedException extends ErrorResponseException {

    private static final String DETAIL =
            "The message broker did not accept the redelivered message; nothing was moved, try again in a moment";

    public RedeliveryNotAcceptedException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, DETAIL), null);
    }
}
