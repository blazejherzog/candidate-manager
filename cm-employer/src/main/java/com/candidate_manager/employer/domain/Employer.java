package com.candidate_manager.employer.domain;

import jakarta.persistence.Column;
import com.candidate_manager.shared.integration.CompanyRegistryLookup;
import com.candidate_manager.shared.integration.RegistryResult;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Getter
@Entity
@Table(name = "employer")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Employer {

    private static final Set<VerificationStatus> IDENTITY_UNDER_REVIEW_OR_APPROVED =
            Set.of(VerificationStatus.PENDING, VerificationStatus.VERIFIED);
    private static final Set<VerificationStatus> VERIFICATION_REQUESTABLE =
            Set.of(VerificationStatus.UNVERIFIED, VerificationStatus.REJECTED);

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

    @Column
    private String nip;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false)
    private VerificationStatus verificationStatus;

    @Column(name = "verification_requested_at")
    private Instant verificationRequestedAt;

    @Column(name = "verification_decided_at")
    private Instant verificationDecidedAt;

    @Column(name = "verification_decided_by")
    private UUID verificationDecidedBy;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "verified_company_name")
    private String verifiedCompanyName;

    @Enumerated(EnumType.STRING)
    @Column(name = "registry_result")
    private RegistryResult registryResult;

    @Column(name = "registry_name")
    private String registryName;

    @Column(name = "registry_vat_status")
    private String registryVatStatus;

    @Column(name = "registry_address")
    private String registryAddress;

    @Column(name = "registry_checked_at")
    private Instant registryCheckedAt;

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
        this.verificationStatus = VerificationStatus.UNVERIFIED;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean hasVersion(long expectedVersion) {
        return version == expectedVersion;
    }

    public boolean isComplete() {
        return companyName != null;
    }

    public boolean canPublishHiringRequests() {
        return verificationStatus == VerificationStatus.VERIFIED;
    }

    public String displayedCompanyName() {
        return verifiedCompanyName != null ? verifiedCompanyName : companyName;
    }

    public void updateDetails(EmployerDetails details, Instant now) {
        boolean identityChanged = !Objects.equals(companyName, details.companyName()) || !Objects.equals(nip, details.nip());
        if (identityChanged && IDENTITY_UNDER_REVIEW_OR_APPROVED.contains(verificationStatus)) {
            verificationStatus = VerificationStatus.UNVERIFIED;
        }
        nip = details.nip();
        firstName = details.firstName();
        lastName = details.lastName();
        phoneNumber = details.phoneNumber();
        companyName = details.companyName();
        companyDescription = details.companyDescription();
        website = details.website();
        cityId = details.cityId();
        updatedAt = now;
    }

    public boolean canRequestVerification() {
        return VERIFICATION_REQUESTABLE.contains(verificationStatus);
    }

    public void requestVerification(CompanyRegistryLookup lookup, Instant now) {
        if (!canRequestVerification()) {
            throw new EmployerVerificationConflictException("The company is already verified or waiting for verification");
        }
        verificationStatus = VerificationStatus.PENDING;
        verificationRequestedAt = now;
        verificationDecidedAt = null;
        verificationDecidedBy = null;
        rejectionReason = null;
        registryResult = lookup.result();
        registryName = lookup.name();
        registryVatStatus = lookup.vatStatus();
        registryAddress = lookup.address();
        registryCheckedAt = now;
        updatedAt = now;
    }

    public void approve(UUID administratorUserId, Instant now) {
        requirePending();
        verificationStatus = VerificationStatus.VERIFIED;
        verifiedCompanyName = companyName;
        decide(administratorUserId, now);
    }

    public void reject(UUID administratorUserId, String reason, Instant now) {
        requirePending();
        verificationStatus = VerificationStatus.REJECTED;
        rejectionReason = reason;
        decide(administratorUserId, now);
    }

    private void decide(UUID administratorUserId, Instant now) {
        verificationDecidedAt = now;
        verificationDecidedBy = administratorUserId;
        updatedAt = now;
    }

    private void requirePending() {
        if (verificationStatus != VerificationStatus.PENDING) {
            throw new EmployerVerificationConflictException("The company is not waiting for verification");
        }
    }
}
