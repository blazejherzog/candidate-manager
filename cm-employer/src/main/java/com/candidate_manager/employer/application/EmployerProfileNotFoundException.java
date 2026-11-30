package com.candidate_manager.employer.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class EmployerProfileNotFoundException extends ErrorResponseException {

    private static final String DETAIL = "Employer profile not found; it is created shortly after registration";

    public EmployerProfileNotFoundException() {
        super(HttpStatus.NOT_FOUND, ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, DETAIL), null);
    }
}
