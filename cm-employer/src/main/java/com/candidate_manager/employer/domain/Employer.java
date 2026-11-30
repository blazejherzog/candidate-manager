package com.candidate_manager.employer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "employer")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Employer {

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

    @Column(name = "company_name")
    private String companyName;

    @Column(name = "company_description")
    private String companyDescription;

    @Column
    private String website;

    @Column(name = "city_id")
    private Long cityId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public Employer(UUID userId, String email, String firstName, String lastName, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean hasVersion(long expectedVersion) {
        return version == expectedVersion;
    }

    public boolean canPublishHiringRequests() {
        return companyName != null;
    }

    public void updateDetails(EmployerDetails details, Instant now) {
        firstName = details.firstName();
        lastName = details.lastName();
        phoneNumber = details.phoneNumber();
        companyName = details.companyName();
        companyDescription = details.companyDescription();
        website = details.website();
        cityId = details.cityId();
        updatedAt = now;
    }
}
