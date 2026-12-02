package com.candidate_manager.shared.integration;

public class CalendarReconnectRequiredException extends CalendarUnavailableException {

    public CalendarReconnectRequiredException(String message) {
        super(message);
    }
}
