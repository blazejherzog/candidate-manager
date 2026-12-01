package com.candidate_manager.notification.application;

import java.util.List;

public record NotificationPage(List<NotificationView> items, int page, int size, long totalElements, int totalPages) {
}
