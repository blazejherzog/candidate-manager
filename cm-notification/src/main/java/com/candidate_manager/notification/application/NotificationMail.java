package com.candidate_manager.notification.application;


import java.util.List;

public record NotificationMail(String to, String firstName, String subject, List<EmailItem> items, String settingsLink) {

    @Override
    public String toString() {
        return "NotificationMail[items=%d]".formatted(items.size());
    }
}
