package com.candidate_manager.notification.application;

import com.candidate_manager.notification.domain.Notification;
import com.candidate_manager.notification.domain.NotificationRepository;
import com.candidate_manager.notification.infrastructure.EmailDeliveryRepository;
import com.candidate_manager.notification.infrastructure.EmailDeliveryRepository.ClaimedDelivery;
import com.candidate_manager.notification.infrastructure.EmailDeliveryRepository.DeliveryOutcome;
import com.candidate_manager.notification.infrastructure.EmailPreferenceRepository;
import com.candidate_manager.shared.directory.UserAccount;
import com.candidate_manager.shared.directory.UserAccountDirectory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailNotificationService {

    private final EmailDeliveryRepository deliveryRepository;
    private final EmailPreferenceRepository preferenceRepository;
    private final NotificationRepository notificationRepository;
    private final UserAccountDirectory userAccountDirectory;
    private final NotificationMailer notificationMailer;
    private final EmailNotificationProperties properties;
    private final TransactionTemplate transactionTemplate;

    public int sendPendingEmails() {
        Instant now = Instant.now();
        List<ClaimedDelivery> claimed = transactionTemplate.execute(transaction -> deliveryRepository.claimReadyRecipients(
                properties.recipientsPerRun(), properties.maxAttempts(), now.minus(properties.collectWindow()), now,
                now.plus(properties.claimDuration())));
        Map<UUID, List<ClaimedDelivery>> byRecipient = claimed.stream().collect(Collectors.groupingBy(ClaimedDelivery::recipientUserId));
        byRecipient.forEach(this::sendTo);
        transactionTemplate.executeWithoutResult(transaction -> deliveryRepository.deleteFinishedBefore(now.minus(properties.retention())));
        return byRecipient.size();
    }

    private void sendTo(UUID recipientUserId, List<ClaimedDelivery> deliveries) {
        Map<UUID, UUID> deliveryOfNotification = deliveries.stream()
                .collect(Collectors.toMap(ClaimedDelivery::notificationId, ClaimedDelivery::id));
        try {
            List<Notification> notifications = transactionTemplate.execute(transaction ->
                    notificationRepository.findAllById(deliveryOfNotification.keySet())).stream()
                    .sorted(Comparator.comparing(Notification::getCreatedAt))
                    .toList();
            boolean enabled = preferenceRepository.isEnabled(recipientUserId);
            Map<Boolean, List<Notification>> wanted = notifications.stream().collect(Collectors.partitioningBy(notification ->
                    enabled || NotificationEmailContent.ACCOUNT_NOTIFICATIONS.contains(notification.getType())));
            Optional<UserAccount> account = wanted.get(true).isEmpty() ? Optional.empty() : userAccountDirectory.findAccount(recipientUserId);
            if (account.isEmpty() || !account.get().emailVerified()) {
                finish(deliveries.stream().map(ClaimedDelivery::id).toList(), DeliveryOutcome.SKIPPED);
                log.info("Skipped {} e-mail notifications of user {}", deliveries.size(), recipientUserId);
                return;
            }
            List<EmailItem> items = wanted.get(true).stream()
                    .map(notification -> NotificationEmailContent.itemOf(notification, properties.frontendUrl()))
                    .toList();
            notificationMailer.send(new NotificationMail(account.get().email(), account.get().firstName(),
                    NotificationEmailContent.subjectOf(items), items, properties.frontendUrl() + "/settings/email"));
            finish(idsOf(wanted.get(true), deliveryOfNotification), DeliveryOutcome.SENT);
            finish(idsOf(wanted.get(false), deliveryOfNotification), DeliveryOutcome.SKIPPED);
            log.info("Sent e-mail with {} notifications to user {}", items.size(), recipientUserId);
        } catch (RuntimeException failure) {
            log.warn("Sending e-mail notifications to user {} failed: {}", recipientUserId, failure.getMessage());
            transactionTemplate.executeWithoutResult(transaction -> deliveryRepository.recordFailedAttempt(
                    deliveries.stream().map(ClaimedDelivery::id).toList(), properties.maxAttempts(), Instant.now()));
        }
    }

    private void finish(List<UUID> deliveryIds, DeliveryOutcome outcome) {
        transactionTemplate.executeWithoutResult(transaction -> deliveryRepository.finish(deliveryIds, outcome, Instant.now()));
    }

    private static List<UUID> idsOf(List<Notification> notifications, Map<UUID, UUID> deliveryOfNotification) {
        return notifications.stream().map(Notification::getId).map(deliveryOfNotification::get).toList();
    }
}
