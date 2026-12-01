package com.candidate_manager.normalization;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.candidate.application.CandidateProfile;
import com.candidate_manager.candidate.application.CandidateProfileChange;
import com.candidate_manager.candidate.application.CandidateProfileService;
import com.candidate_manager.catalog.application.CatalogService;
import com.candidate_manager.catalog.application.SkillNormalizationService;
import com.candidate_manager.catalog.application.SkillSuggestion;
import com.candidate_manager.catalog.infrastructure.SkillNormalizationRepository;
import com.candidate_manager.matching.MatchingTestData;
import com.candidate_manager.matching.MatchingTestData.ProfileSpec;
import com.candidate_manager.matching.MatchingTestData.RequestSpec;
import com.candidate_manager.shared.integration.SkillJudgement;
import com.candidate_manager.shared.profile.WorkMode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.candidate_manager.matching.MatchingTestData.KRAKOW;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SkillNormalizationIntegrationTest {

    private static final String FORKLIFT = "obsługiwać podnośnik widłowy";

    @Autowired
    private MatchingTestData data;

    @Autowired
    private ScriptedSkillNormalizer normalizer;

    @Autowired
    private SkillNormalizationService normalizationService;

    @Autowired
    private SkillNormalizationRepository normalizationRepository;

    @Autowired
    private CandidateProfileService candidateProfileService;

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void mergesCustomSkillIntoCatalogSkillEverywhereAndMatchesAgain() {
        String customSkill = "Wózek widłowy " + uniqueWord();
        UUID catalogSkill = catalogSkillLabelled(FORKLIFT);
        UUID recruiter = data.recruiter();
        UUID request = data.publishedRequest(recruiter, RequestSpec.remote(List.of(FORKLIFT)));
        UUID customRequest = data.publishedRequest(recruiter, RequestSpec.remote(List.of(customSkill)));
        UUID candidate = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        UUID customSkillId = customSkillLabelled(customSkill);
        long versionBeforeMerge = candidateProfileService.findProfile(candidate).version();
        assertThat(data.matchedCandidateUsers(request)).doesNotContain(candidate);
        normalizer.script(customSkill, List.of("podnośnik widłowy"), candidates -> candidates.stream()
                .filter(skill -> skill.id().equals(catalogSkill)).findFirst()
                .map(skill -> SkillJudgement.sameAs(skill.id())).orElseGet(SkillJudgement::newSkill));

        normalizationService.normalizePendingSkills();

        data.relayAndAwait(() -> data.matchedCandidateUsers(request).contains(candidate));
        assertThat(statusOf(customSkillId)).isEqualTo("MERGED");
        assertThat(skillsOfCandidate(candidate)).containsExactly(catalogSkill);
        assertThat(candidateProfileService.findProfile(candidate).version()).isEqualTo(versionBeforeMerge + 1);
        data.relayAndAwait(() -> skillsOfRequest(customRequest).equals(List.of(catalogSkill)));
        assertThat(data.matchedCandidateUsers(customRequest)).contains(candidate);
        assertThat(catalogService.suggestSkills(customSkill, 5)).extracting(SkillSuggestion::id).containsExactly(catalogSkill);
    }

    @Test
    void savesCatalogSkillWhenOutdatedFormStillSendsMergedCustomSkill() {
        String customSkill = "Wózek widłowy czołowy " + uniqueWord();
        UUID catalogSkill = catalogSkillLabelled(FORKLIFT);
        UUID candidate = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        UUID customSkillId = customSkillLabelled(customSkill);
        normalizer.script(customSkill, List.of("podnośnik widłowy"), candidates -> SkillJudgement.sameAs(catalogSkill));
        normalizationService.normalizePendingSkills();
        data.relayAndAwait(() -> skillsOfCandidate(candidate).equals(List.of(catalogSkill)));
        long version = candidateProfileService.findProfile(candidate).version();

        CandidateProfile saved = candidateProfileService.updateProfile(candidate, new CandidateProfileChange("Jan", "Kowalski",
                null, KRAKOW, false, Set.of(WorkMode.REMOTE), Set.of(customSkillId), List.of(), null, null, null), version);

        assertThat(saved.skills()).extracting(skill -> skill.id()).containsExactly(catalogSkill);
    }

    @Test
    void promotesRealSkillWithoutCatalogEquivalentToSuggestions() {
        String customSkill = "Uprawnienia SEP do 1 kV " + uniqueWord();
        UUID candidate = data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        assertThat(candidateProfileService.findProfile(candidate).skills().getFirst().reviewPending()).isTrue();
        normalizer.script(customSkill, List.of("uprawnienia elektryczne"), candidates -> SkillJudgement.newSkill());

        normalizationService.normalizePendingSkills();

        assertThat(statusOf(customSkillLabelled(customSkill))).isEqualTo("PROMOTED");
        assertThat(catalogService.suggestSkills(customSkill, 5)).extracting(SkillSuggestion::label).containsExactly(customSkill);
        assertThat(candidateProfileService.findProfile(candidate).skills().getFirst())
                .matches(skill -> skill.verified() && !skill.reviewPending());
    }

    @Test
    void rejectsTextThatIsNotASkillAndKeepsItHidden() {
        String customSkill = "qwertyuiop " + uniqueWord();
        data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        normalizer.script(customSkill, List.of(), candidates -> SkillJudgement.notASkill());

        normalizationService.normalizePendingSkills();

        assertThat(statusOf(customSkillLabelled(customSkill))).isEqualTo("REJECTED");
        assertThat(catalogService.suggestSkills(customSkill, 5)).isEmpty();
    }

    @Test
    void keepsFirstDecisionWhenWorkerWithExpiredClaimFinishesLate() {
        String customSkill = "Uprawnienia UDT " + uniqueWord();
        data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        normalizer.script(customSkill, List.of(), candidates -> SkillJudgement.newSkill());
        normalizationService.normalizePendingSkills();
        UUID customSkillId = customSkillLabelled(customSkill);

        boolean lateMergeApplied = transactionTemplate.execute(transaction ->
                normalizationRepository.markMerged(customSkillId, catalogSkillLabelled(FORKLIFT)));

        assertThat(lateMergeApplied).isFalse();
        assertThat(statusOf(customSkillId)).isEqualTo("PROMOTED");
    }

    @Test
    void retriesFailuresAndGivesUpAfterMaximumAttempts() {
        String customSkill = "Nieobsłużona umiejętność " + uniqueWord();
        data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        UUID customSkillId = customSkillLabelled(customSkill);

        for (int attempt = 1; attempt <= 6; attempt++) {
            normalizationService.normalizePendingSkills();
        }

        assertThat(statusOf(customSkillId)).isEqualTo("PENDING");
        assertThat(attemptsOf(customSkillId)).isEqualTo(5);
    }

    @Test
    void treatsChoiceOutsideTheCandidatesAsFailedAttempt() {
        String customSkill = "Zmyślona umiejętność " + uniqueWord();
        data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        UUID customSkillId = customSkillLabelled(customSkill);
        normalizer.script(customSkill, List.of(), candidates -> SkillJudgement.sameAs(UUID.randomUUID()));

        normalizationService.normalizePendingSkills();

        assertThat(statusOf(customSkillId)).isEqualTo("PENDING");
        assertThat(attemptsOf(customSkillId)).isGreaterThanOrEqualTo(1);
    }

    @Test
    void givesEachPendingSkillToOneWorkerAtATime() {
        String customSkill = "Umiejętność do podziału " + uniqueWord();
        data.candidateWith(ProfileSpec.remoteIn(KRAKOW, List.of(customSkill)));
        UUID customSkillId = customSkillLabelled(customSkill);
        Instant now = Instant.now();

        List<UUID> firstWorker = claim(now);
        List<UUID> secondWorker = claim(now);
        List<UUID> afterClaimExpired = claim(now.plus(10, ChronoUnit.MINUTES));

        assertThat(firstWorker).contains(customSkillId);
        assertThat(secondWorker).doesNotContain(customSkillId);
        assertThat(afterClaimExpired).contains(customSkillId);
    }

    private List<UUID> claim(Instant now) {
        return transactionTemplate.execute(transaction -> normalizationRepository.claimPending(500, 5, now, now.plus(5, ChronoUnit.MINUTES)))
                .stream().map(SkillNormalizationRepository.CustomSkillToNormalize::id).toList();
    }

    private UUID catalogSkillLabelled(String label) {
        return jdbcTemplate.queryForObject("SELECT id FROM skill WHERE preferred_label = ? AND esco_uri IS NOT NULL", UUID.class, label);
    }

    private UUID customSkillLabelled(String label) {
        return jdbcTemplate.queryForObject("SELECT id FROM skill WHERE preferred_label = ? AND custom_search_label IS NOT NULL", UUID.class, label);
    }

    private String statusOf(UUID skillId) {
        return jdbcTemplate.queryForObject("SELECT normalization_status FROM skill WHERE id = ?", String.class, skillId);
    }

    private int attemptsOf(UUID skillId) {
        return jdbcTemplate.queryForObject("SELECT normalization_attempts FROM skill WHERE id = ?", Integer.class, skillId);
    }

    private List<UUID> skillsOfCandidate(UUID userId) {
        return jdbcTemplate.queryForList("""
                SELECT skill_id FROM candidate_skill JOIN candidate ON candidate.id = candidate_skill.candidate_id
                WHERE candidate.user_id = ?
                """, UUID.class, userId);
    }

    private List<UUID> skillsOfRequest(UUID hiringRequestId) {
        return jdbcTemplate.queryForList("SELECT skill_id FROM hiring_request_skill WHERE hiring_request_id = ?", UUID.class, hiringRequestId);
    }

    private static String uniqueWord() {
        return UUID.randomUUID().toString().replaceAll("[^a-f]", "");
    }
}
