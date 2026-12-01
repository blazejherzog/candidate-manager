package com.candidate_manager.matching.domain;

import jakarta.persistence.Column;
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
import java.util.Set;
import java.util.UUID;

@Getter
@Entity
@Table(name = "candidate_match")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Match {

    private static final Set<MatchStatus> CANDIDATE_REVEALED = Set.of(
            MatchStatus.CANDIDATE_INTERESTED, MatchStatus.RECRUITER_CONFIRMED, MatchStatus.RECRUITER_DECLINED);

    @Id
    private UUID id;

    @Column(name = "hiring_request_id", nullable = false)
    private UUID hiringRequestId;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "matched_skill_count", nullable = false)
    private int matchedSkillCount;

    @Column(name = "required_skill_count", nullable = false)
    private int requiredSkillCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MatchStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "candidate_responded_at")
    private Instant candidateRespondedAt;

    @Column(name = "recruiter_responded_at")
    private Instant recruiterRespondedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public boolean hasVersion(long expectedVersion) {
        return version == expectedVersion;
    }

    public boolean revealsCandidate() {
        return CANDIDATE_REVEALED.contains(status);
    }

    public boolean revealsRecruiter() {
        return status == MatchStatus.RECRUITER_CONFIRMED;
    }

    public MatchState stateFor(boolean requestStillOpen) {
        if (status == MatchStatus.PROPOSED && !requestStillOpen) {
            return MatchState.EXPIRED;
        }
        return MatchState.valueOf(status.name());
    }

    public void answerByCandidate(boolean interested, boolean requestStillOpen, Instant now) {
        if (status != MatchStatus.PROPOSED) {
            throw new MatchStateConflictException("The proposal was already answered");
        }
        if (!requestStillOpen) {
            throw new MatchStateConflictException("The hiring request is closed or expired");
        }
        status = interested ? MatchStatus.CANDIDATE_INTERESTED : MatchStatus.CANDIDATE_DECLINED;
        candidateRespondedAt = now;
    }

    public void answerByRecruiter(boolean confirmed, Instant now) {
        if (status != MatchStatus.CANDIDATE_INTERESTED) {
            throw new MatchStateConflictException("Only a candidate who is interested can be confirmed or declined");
        }
        status = confirmed ? MatchStatus.RECRUITER_CONFIRMED : MatchStatus.RECRUITER_DECLINED;
        recruiterRespondedAt = now;
    }
}
