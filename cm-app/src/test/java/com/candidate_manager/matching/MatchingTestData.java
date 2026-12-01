package com.candidate_manager.matching;

import com.candidate_manager.candidate.application.CandidateProfile;
import com.candidate_manager.candidate.application.CandidateProfileChange;
import com.candidate_manager.candidate.application.CandidateProfileService;
import com.candidate_manager.employer.application.EmployerProfileService;
import com.candidate_manager.employer.domain.EmployerDetails;
import com.candidate_manager.hiring.application.HiringRequestChange;
import com.candidate_manager.hiring.application.HiringRequestDetails;
import com.candidate_manager.hiring.application.HiringRequestService;
import com.candidate_manager.shared.config.messaging.outbox.OutboxRelay;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;

import static com.candidate_manager.messaging.OutboxRelayTestSupport.relayAllPendingEvents;
import static org.awaitility.Awaitility.await;

@TestComponent
@RequiredArgsConstructor
public class MatchingTestData {

    public static final long KRAKOW = 3094802L;
    public static final long WIELICZKA = 755889L;
    public static final long BOCHNIA = 775758L;
    public static final long GDANSK = 3099434L;

    private final CandidateProfileService candidateProfileService;
    private final EmployerProfileService employerProfileService;
    private final HiringRequestService hiringRequestService;
    private final OutboxRelay outboxRelay;
    private final JdbcTemplate jdbcTemplate;

    public List<String> uniqueSkills(int count) {
        String batch = UUID.randomUUID().toString().substring(0, 8);
        return IntStream.rangeClosed(1, count).mapToObj(number -> "Umiejętność " + batch + " " + number).toList();
    }

    public UUID recruiter() {
        UUID userId = UUID.randomUUID();
        employerProfileService.createProfile(userId, userId + "@example.com", "Ewa", "Zielińska");
        employerProfileService.updateProfile(userId, new EmployerDetails("Ewa", "Zielińska", null, "Acme", null, null, null), 0);
        return userId;
    }

    public UUID publishedRequest(UUID recruiterId, RequestSpec spec) {
        HiringRequestDetails draft = hiringRequestService.createDraft(recruiterId, new HiringRequestChange("Stanowisko",
                null, Set.of(), spec.skills(), spec.workMode(), spec.cityId(), spec.radiusKm(), spec.minEducationLevel(),
                spec.fieldOfStudyCodes(), spec.minExperience()));
        HiringRequestDetails published = hiringRequestService.publish(recruiterId, draft.id(), draft.version());
        relayAndAwait(() -> requestKnown(published.id()));
        return published.id();
    }

    public void close(UUID recruiterId, UUID hiringRequestId) {
        HiringRequestDetails request = hiringRequestService.find(recruiterId, hiringRequestId);
        hiringRequestService.close(recruiterId, hiringRequestId, request.version());
        relayAndAwait(() -> Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT closed FROM matching_request WHERE hiring_request_id = ?", Boolean.class, hiringRequestId)));
    }

    public UUID candidate() {
        UUID userId = UUID.randomUUID();
        candidateProfileService.createProfile(userId, userId + "@example.com", "Jan", "Kowalski");
        return userId;
    }

    public UUID candidateWith(ProfileSpec spec) {
        UUID userId = candidate();
        update(userId, spec);
        return userId;
    }

    public CandidateProfile update(UUID userId, ProfileSpec spec) {
        long version = candidateProfileService.findProfile(userId).version();
        CandidateProfile profile = candidateProfileService.updateProfile(userId, new CandidateProfileChange("Jan", "Kowalski",
                null, spec.cityId(), spec.willingToRelocate(), spec.workModes(), Set.of(), spec.skills(),
                spec.educationLevel(), spec.fieldOfStudyCode(), spec.experience()), version);
        relayAndAwait(() -> candidateVersionKnown(profile.id(), profile.version()));
        return profile;
    }

    public UUID candidateIdOf(UUID userId) {
        return candidateProfileService.findProfile(userId).id();
    }

    public List<UUID> matchedCandidateUsers(UUID hiringRequestId) {
        return jdbcTemplate.queryForList("""
                SELECT candidate.user_id FROM candidate_match
                JOIN candidate ON candidate.id = candidate_match.candidate_id
                WHERE candidate_match.hiring_request_id = ?
                """, UUID.class, hiringRequestId);
    }

    public void relayAndAwait(Callable<Boolean> condition) {
        relayAllPendingEvents(outboxRelay);
        await().atMost(Duration.ofSeconds(15)).until(condition);
    }

    private boolean requestKnown(UUID hiringRequestId) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matching_request WHERE hiring_request_id = ?",
                Integer.class, hiringRequestId) == 1;
    }

    private boolean candidateVersionKnown(UUID candidateId, long version) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM matching_candidate WHERE candidate_id = ? AND profile_version = ?",
                Integer.class, candidateId, version) == 1;
    }

    public record RequestSpec(List<String> skills, WorkMode workMode, Long cityId, Integer radiusKm,
                              EducationLevel minEducationLevel, Set<String> fieldOfStudyCodes, ExperienceRange minExperience) {

        public static RequestSpec remote(List<String> skills) {
            return new RequestSpec(skills, WorkMode.REMOTE, null, null, null, Set.of(), null);
        }

        public static RequestSpec onsite(List<String> skills, long cityId, int radiusKm) {
            return new RequestSpec(skills, WorkMode.ONSITE, cityId, radiusKm, null, Set.of(), null);
        }
    }

    public record ProfileSpec(List<String> skills, Long cityId, boolean willingToRelocate, Set<WorkMode> workModes,
                              EducationLevel educationLevel, String fieldOfStudyCode, ExperienceRange experience) {

        public static ProfileSpec remoteIn(long cityId, List<String> skills) {
            return new ProfileSpec(skills, cityId, false, Set.of(WorkMode.REMOTE), null, null, null);
        }

        public static ProfileSpec onsiteIn(long cityId, List<String> skills) {
            return new ProfileSpec(skills, cityId, false, Set.of(WorkMode.ONSITE), null, null, null);
        }

        public ProfileSpec relocating() {
            return new ProfileSpec(skills, cityId, true, workModes, educationLevel, fieldOfStudyCode, experience);
        }

        public ProfileSpec withEducation(EducationLevel level, String fieldOfStudy, ExperienceRange experienceRange) {
            return new ProfileSpec(skills, cityId, willingToRelocate, workModes, level, fieldOfStudy, experienceRange);
        }
    }
}
