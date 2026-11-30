package com.candidate_manager.hiring.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class HiringRequestNotFoundException extends ErrorResponseException {

    private static final String DETAIL = "Hiring request not found";

    public HiringRequestNotFoundException() {
        super(HttpStatus.NOT_FOUND, ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, DETAIL), null);
    }
}
