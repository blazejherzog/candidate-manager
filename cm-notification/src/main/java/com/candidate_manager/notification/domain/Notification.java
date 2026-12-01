package com.candidate_manager.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "notification")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {

    @Id
    private UUID id;

    @Column(name = "source_event_id", nullable = false, unique = true)
    private UUID sourceEventId;

    @Column(name = "recipient_user_id", nullable = false)
    private UUID recipientUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type;

    @Column(name = "match_id", nullable = false)
    private UUID matchId;

    @Column(name = "hiring_request_id", nullable = false)
    private UUID hiringRequestId;

    @Column(name = "position_name", nullable = false)
    private String positionName;

    @Column(name = "company_name")
    private String companyName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    public Notification(UUID sourceEventId, UUID recipientUserId, NotificationType type, UUID matchId,
                        UUID hiringRequestId, String positionName, String companyName, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.sourceEventId = sourceEventId;
        this.recipientUserId = recipientUserId;
        this.type = type;
        this.matchId = matchId;
        this.hiringRequestId = hiringRequestId;
        this.positionName = positionName;
        this.companyName = companyName;
        this.createdAt = createdAt;
    }

    public void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }
}
