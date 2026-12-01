package com.candidate_manager.notification.application;

import com.candidate_manager.notification.domain.NotificationType;

import java.time.Instant;
import java.util.UUID;

public record NotificationView(UUID id, NotificationType type, UUID matchId, UUID hiringRequestId, String positionName,
                               String companyName, Instant createdAt, boolean read) {
}
