package com.candidate_manager.catalog.application;

import com.candidate_manager.catalog.domain.SearchPhrase;
import com.candidate_manager.catalog.domain.SearchText;
import com.candidate_manager.catalog.infrastructure.SkillNormalizationRepository;
import com.candidate_manager.catalog.infrastructure.SkillNormalizationRepository.CustomSkillToNormalize;
import com.candidate_manager.catalog.infrastructure.SkillSuggestionRepository;
import com.candidate_manager.shared.config.messaging.publisher.EventPublisher;
import com.candidate_manager.shared.event.SkillMergedEvent;
import com.candidate_manager.shared.integration.SkillCandidate;
import com.candidate_manager.shared.integration.SkillJudgement;
import com.candidate_manager.shared.integration.SkillNormalizer;
import com.candidate_manager.shared.integration.SkillVerdict;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SkillNormalizationService {

    private final SkillNormalizationRepository normalizationRepository;
    private final SkillSuggestionRepository skillSuggestionRepository;
    private final SkillNormalizer skillNormalizer;
    private final SkillNormalizationProperties properties;
    private final EventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;

    public int normalizePendingSkills() {
        Instant now = Instant.now();
        List<CustomSkillToNormalize> skills = transactionTemplate.execute(transaction -> normalizationRepository.claimPending(
                properties.batchSize(), properties.maxAttempts(), now, now.plus(properties.claimDuration())));
        skills.forEach(this::normalize);
        return skills.size();
    }

    public SkillDecision decide(String label) {
        Map<UUID, SkillCandidate> candidates = catalogCandidatesFor(label);
        return new SkillDecision(skillNormalizer.judge(label, List.copyOf(candidates.values())), candidates);
    }

    private void normalize(CustomSkillToNormalize skill) {
        SkillJudgement judgement;
        Map<UUID, SkillCandidate> candidates;
        try {
            SkillDecision decision = decide(skill.label());
            judgement = decision.judgement();
            candidates = decision.candidates();
        } catch (RuntimeException failure) {
            log.warn("Normalization of custom skill {} failed: {}", skill.id(), failure.getMessage());
            transactionTemplate.executeWithoutResult(transaction -> normalizationRepository.recordFailedAttempt(skill.id()));
            return;
        }
        if (judgement.verdict() == SkillVerdict.SAME_AS_CANDIDATE && !candidates.containsKey(judgement.candidateSkillId())) {
            log.warn("Normalization of custom skill {} chose a skill outside the candidates", skill.id());
            transactionTemplate.executeWithoutResult(transaction -> normalizationRepository.recordFailedAttempt(skill.id()));
            return;
        }
        transactionTemplate.executeWithoutResult(transaction -> apply(skill, judgement));
    }

    private Map<UUID, SkillCandidate> catalogCandidatesFor(String label) {
        Map<UUID, SkillCandidate> candidates = new LinkedHashMap<>();
        List<String> phrases = new ArrayList<>(List.of(label));
        phrases.addAll(skillNormalizer.searchPhrasesFor(label));
        for (String phrase : phrases) {
            Optional<SearchPhrase> searchPhrase = SearchPhrase.of(phrase);
            if (searchPhrase.isEmpty()) {
                continue;
            }
            transactionTemplate.execute(transaction ->
                            skillSuggestionRepository.findSuggestions(searchPhrase.get(), properties.suggestionsPerPhrase()))
                    .forEach(suggestion -> candidates.putIfAbsent(suggestion.id(), new SkillCandidate(suggestion.id(), suggestion.label())));
            if (candidates.size() >= properties.maxCandidates()) {
                break;
            }
        }
        return candidates;
    }

    public record SkillDecision(SkillJudgement judgement, Map<UUID, SkillCandidate> candidates) {
    }

    private void apply(CustomSkillToNormalize skill, SkillJudgement judgement) {
        String searchLabel = SearchText.normalize(skill.label());
        switch (judgement.verdict()) {
            case SAME_AS_CANDIDATE -> {
                if (normalizationRepository.markMerged(skill.id(), judgement.candidateSkillId())) {
                    normalizationRepository.addAlias(judgement.candidateSkillId(), skill.label(), searchLabel);
                    eventPublisher.publish(new SkillMergedEvent(UUID.randomUUID(), Instant.now(), skill.id(), judgement.candidateSkillId()));
                    log.info("Merged custom skill {} into catalog skill {}", skill.id(), judgement.candidateSkillId());
                }
            }
            case NEW_SKILL -> {
                if (normalizationRepository.markPromoted(skill.id())) {
                    normalizationRepository.addAlias(skill.id(), skill.label(), searchLabel);
                    log.info("Promoted custom skill {} to suggestions", skill.id());
                }
            }
            case NOT_A_SKILL -> {
                if (normalizationRepository.markRejected(skill.id())) {
                    log.info("Rejected custom skill {}", skill.id());
                }
            }
        }
    }
}
