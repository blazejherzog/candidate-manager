package com.candidate_manager.meeting.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class CalendarTemporarilyUnavailableException extends ErrorResponseException {

    private static final String DETAIL = "The calendar is temporarily unavailable; try again in a moment";

    public CalendarTemporarilyUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, DETAIL), null);
    }
}
