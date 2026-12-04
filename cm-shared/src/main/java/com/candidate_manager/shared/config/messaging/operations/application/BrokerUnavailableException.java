package com.candidate_manager.shared.config.messaging.operations.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class BrokerUnavailableException extends ErrorResponseException {

    private static final String DETAIL = "The message broker is unavailable; try again in a moment";

    public BrokerUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, DETAIL), cause);
    }
}
