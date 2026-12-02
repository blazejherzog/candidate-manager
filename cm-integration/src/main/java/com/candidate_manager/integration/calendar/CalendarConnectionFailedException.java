package com.candidate_manager.integration.calendar;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class CalendarConnectionFailedException extends ErrorResponseException {

    private static final String DETAIL = "The calendar authorization is invalid or expired; connect the calendar again";

    public CalendarConnectionFailedException() {
        super(HttpStatus.BAD_REQUEST, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, DETAIL), null);
    }
}
