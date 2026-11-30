package com.candidate_manager.shared.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

import java.util.List;
import java.util.Map;

public class InvalidFieldsException extends ErrorResponseException {

    private static final String DETAIL = "Invalid request content.";

    public InvalidFieldsException(List<FieldError> fieldErrors) {
        super(HttpStatus.BAD_REQUEST, problemWith(fieldErrors), null);
    }

    private static ProblemDetail problemWith(List<FieldError> fieldErrors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, DETAIL);
        problem.setProperty("errors", fieldErrors.stream()
                .map(error -> Map.of("field", error.field(), "message", error.message()))
                .toList());
        return problem;
    }

    public record FieldError(String field, String message) {
    }
}
