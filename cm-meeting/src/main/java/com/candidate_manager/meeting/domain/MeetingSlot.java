package com.candidate_manager.meeting.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "meeting_slot")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeetingSlot {

    @Id
    private UUID id;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(nullable = false)
    private boolean taken;

    MeetingSlot(Instant startsAt, Instant endsAt) {
        this.id = UUID.randomUUID();
        this.startsAt = startsAt;
        this.endsAt = endsAt;
    }

    public boolean isAvailableAt(Instant now) {
        return !taken && startsAt.isAfter(now);
    }

    void reschedule(Instant newEndsAt) {
        endsAt = newEndsAt;
        taken = false;
    }

    void markTaken() {
        taken = true;
    }
}
