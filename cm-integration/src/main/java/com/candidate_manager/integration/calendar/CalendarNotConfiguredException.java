package com.candidate_manager.integration.calendar;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class CalendarNotConfiguredException extends ErrorResponseException {

    private static final String DETAIL = "Calendar integration is not configured on this server";

    public CalendarNotConfiguredException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, DETAIL), null);
    }
}
