package com.candidate_manager.candidate.application;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

import java.util.List;
import java.util.Map;

public class InvalidCandidateProfileException extends ErrorResponseException {

    private static final String DETAIL = "Invalid request content.";

    public InvalidCandidateProfileException(List<Map<String, String>> fieldErrors) {
        super(HttpStatus.BAD_REQUEST, problemWith(fieldErrors), null);
    }

    private static ProblemDetail problemWith(List<Map<String, String>> fieldErrors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, DETAIL);
        problem.setProperty("errors", fieldErrors);
        return problem;
    }
}
