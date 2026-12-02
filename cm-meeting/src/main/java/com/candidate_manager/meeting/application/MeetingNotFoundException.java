package com.candidate_manager.meeting.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class MeetingNotFoundException extends ErrorResponseException {

    private static final String DETAIL = "Meeting not found";

    public MeetingNotFoundException() {
        super(HttpStatus.NOT_FOUND, ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, DETAIL), null);
    }
}
