package com.candidate_manager.notification.application;

import com.candidate_manager.notification.domain.Notification;
import com.candidate_manager.notification.domain.NotificationRepository;
import com.candidate_manager.notification.domain.NotificationType;
import com.candidate_manager.notification.infrastructure.EmailDeliveryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final NotificationRepository notificationRepository;
    private final EmailDeliveryRepository emailDeliveryRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(UUID sourceEventId, UUID recipientUserId, NotificationType type, UUID matchId,
                       UUID hiringRequestId, String positionName, String companyName) {
        Notification notification = notificationRepository.save(new Notification(sourceEventId, recipientUserId, type,
                matchId, hiringRequestId, positionName, companyName, Instant.now()));
        notificationRepository.flush();
        emailDeliveryRepository.enqueue(notification.getId(), recipientUserId, notification.getCreatedAt());
        log.info("Created {} notification {} for user {}", type, notification.getId(), recipientUserId);
    }

    @Transactional(readOnly = true)
    public NotificationPage list(UUID recipientUserId, int page, int size) {
        var notifications = notificationRepository.findByRecipientUserId(recipientUserId, PageRequest.of(page, size, NEWEST_FIRST));
        return new NotificationPage(notifications.getContent().stream().map(NotificationService::toView).toList(),
                page, size, notifications.getTotalElements(), notifications.getTotalPages());
    }

    @Transactional(readOnly = true)
    public UnreadNotificationCount countUnread(UUID recipientUserId) {
        return new UnreadNotificationCount(notificationRepository.countByRecipientUserIdAndReadAtIsNull(recipientUserId));
    }

    @Transactional
    public NotificationView markRead(UUID recipientUserId, UUID notificationId) {
        Notification notification = notificationRepository.findByIdAndRecipientUserId(notificationId, recipientUserId)
                .orElseThrow(NotificationNotFoundException::new);
        notification.markRead(Instant.now());
        return toView(notification);
    }

    @Transactional
    public UnreadNotificationCount markAllRead(UUID recipientUserId) {
        notificationRepository.markAllRead(recipientUserId, Instant.now());
        return new UnreadNotificationCount(0);
    }

    private static NotificationView toView(Notification notification) {
        return new NotificationView(notification.getId(), notification.getType(), notification.getMatchId(),
                notification.getHiringRequestId(), notification.getPositionName(), notification.getCompanyName(),
                notification.getCreatedAt(), notification.getReadAt() != null);
    }
}
