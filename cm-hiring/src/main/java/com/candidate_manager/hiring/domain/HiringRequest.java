package com.candidate_manager.hiring.domain;

import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Getter
@Entity
@Table(name = "hiring_request")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HiringRequest {

    public static final int OPEN_DAYS = 60;
    private static final int BATCH_SIZE = 100;

    @Id
    private UUID id;

    @Column(name = "recruiter_user_id", nullable = false)
    private UUID recruiterUserId;

    @Column(name = "position_name", nullable = false)
    private String positionName;

    @Column
    private String description;

    @ElementCollection
    @BatchSize(size = BATCH_SIZE)
    @CollectionTable(name = "hiring_request_skill", joinColumns = @JoinColumn(name = "hiring_request_id"))
    @Column(name = "skill_id", nullable = false)
    private Set<UUID> skillIds = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "work_mode")
    private WorkMode workMode;

    @Column(name = "city_id")
    private Long cityId;

    @Column(name = "radius_km")
    private Integer radiusKm;

    @Enumerated(EnumType.STRING)
    @Column(name = "min_education_level")
    private EducationLevel minEducationLevel;

    @ElementCollection
    @BatchSize(size = BATCH_SIZE)
    @CollectionTable(name = "hiring_request_field_of_study", joinColumns = @JoinColumn(name = "hiring_request_id"))
    @Column(name = "field_of_study_code", nullable = false)
    private Set<String> fieldOfStudyCodes = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "min_experience")
    private ExperienceRange minExperience;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HiringRequestStatus status;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "open_until")
    private LocalDate openUntil;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public HiringRequest(UUID recruiterUserId, HiringRequestContent content, Instant now) {
        this.id = UUID.randomUUID();
        this.recruiterUserId = recruiterUserId;
        this.status = HiringRequestStatus.DRAFT;
        this.createdAt = now;
        applyContent(content, now);
    }

    public boolean isOwnedBy(UUID userId) {
        return recruiterUserId.equals(userId);
    }

    public boolean hasVersion(long expectedVersion) {
        return version == expectedVersion;
    }

    public HiringRequestState stateOn(LocalDate today) {
        return switch (status) {
            case DRAFT -> HiringRequestState.DRAFT;
            case CLOSED -> HiringRequestState.CLOSED;
            case OPEN -> today.isAfter(openUntil) ? HiringRequestState.EXPIRED : HiringRequestState.OPEN;
        };
    }

    public HiringRequestContent content() {
        return new HiringRequestContent(positionName, description, Set.copyOf(skillIds), workMode, cityId, radiusKm,
                minEducationLevel, Set.copyOf(fieldOfStudyCodes), minExperience);
    }

    public void updateContent(HiringRequestContent content, Instant now) {
        requireDraft("A published hiring request cannot be changed; close it or duplicate it as a new draft");
        applyContent(content, now);
    }

    public void requireDraft(String detail) {
        if (status != HiringRequestStatus.DRAFT) {
            throw new HiringRequestStateConflictException(detail);
        }
    }

    public void publish(LocalDate today, Instant now) {
        requireDraft("The hiring request is already published");
        status = HiringRequestStatus.OPEN;
        publishedAt = now;
        openUntil = today.plusDays(OPEN_DAYS);
        updatedAt = now;
    }

    public void close(Instant now) {
        if (status != HiringRequestStatus.OPEN) {
            throw new HiringRequestStateConflictException("Only a published hiring request can be closed");
        }
        status = HiringRequestStatus.CLOSED;
        closedAt = now;
        updatedAt = now;
    }

    private void applyContent(HiringRequestContent content, Instant now) {
        positionName = content.positionName();
        description = content.description();
        skillIds.clear();
        skillIds.addAll(content.skillIds());
        workMode = content.workMode();
        cityId = content.cityId();
        radiusKm = content.radiusKm();
        minEducationLevel = content.minEducationLevel();
        fieldOfStudyCodes.clear();
        fieldOfStudyCodes.addAll(content.fieldOfStudyCodes());
        minExperience = content.minExperience();
        updatedAt = now;
    }
}
