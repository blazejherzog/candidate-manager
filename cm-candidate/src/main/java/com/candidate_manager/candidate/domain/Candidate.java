package com.candidate_manager.candidate.domain;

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

import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Getter
@Entity
@Table(name = "candidate")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Candidate {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Column(name = "phone_number")
    private String phoneNumber;

    @Column(name = "city_id")
    private Long cityId;

    @Column(name = "willing_to_relocate", nullable = false)
    private boolean willingToRelocate;

    @ElementCollection
    @CollectionTable(name = "candidate_work_mode", joinColumns = @JoinColumn(name = "candidate_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "work_mode", nullable = false)
    private Set<WorkMode> workModes = EnumSet.noneOf(WorkMode.class);

    @ElementCollection
    @CollectionTable(name = "candidate_skill", joinColumns = @JoinColumn(name = "candidate_id"))
    @Column(name = "skill_id", nullable = false)
    private Set<UUID> skillIds = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "education_level")
    private EducationLevel educationLevel;

    @Column(name = "field_of_study_code")
    private String fieldOfStudyCode;

    @Enumerated(EnumType.STRING)
    @Column
    private ExperienceRange experience;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public Candidate(UUID userId, String email, String firstName, String lastName) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    public boolean hasVersion(long expectedVersion) {
        return version == expectedVersion;
    }

    public boolean isComplete() {
        return cityId != null && !workModes.isEmpty() && !skillIds.isEmpty();
    }

    public void updateDetails(CandidateDetails details, Instant now) {
        firstName = details.firstName();
        lastName = details.lastName();
        phoneNumber = details.phoneNumber();
        cityId = details.cityId();
        willingToRelocate = details.willingToRelocate();
        workModes.clear();
        workModes.addAll(details.workModes());
        skillIds.clear();
        skillIds.addAll(details.skillIds());
        educationLevel = details.educationLevel();
        fieldOfStudyCode = details.fieldOfStudyCode();
        experience = details.experience();
        updatedAt = now;
    }
}
