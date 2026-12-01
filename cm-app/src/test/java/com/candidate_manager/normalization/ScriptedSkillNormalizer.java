package com.candidate_manager.normalization;

import com.candidate_manager.shared.integration.SkillCandidate;
import com.candidate_manager.shared.integration.SkillJudgement;
import com.candidate_manager.shared.integration.SkillNormalizationUnavailableException;
import com.candidate_manager.shared.integration.SkillNormalizer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public class ScriptedSkillNormalizer implements SkillNormalizer {

    private final Map<String, List<String>> searchPhrases = new ConcurrentHashMap<>();
    private final Map<String, Function<List<SkillCandidate>, SkillJudgement>> judgements = new ConcurrentHashMap<>();

    public void script(String customSkill, List<String> phrases, Function<List<SkillCandidate>, SkillJudgement> judgement) {
        searchPhrases.put(customSkill, phrases);
        judgements.put(customSkill, judgement);
    }

    @Override
    public List<String> searchPhrasesFor(String customSkill) {
        return searchPhrases.getOrDefault(customSkill, List.of());
    }

    @Override
    public SkillJudgement judge(String customSkill, List<SkillCandidate> candidates) {
        Function<List<SkillCandidate>, SkillJudgement> judgement = judgements.get(customSkill);
        if (judgement == null) {
            throw new SkillNormalizationUnavailableException("No scripted answer for this skill", null);
        }
        return judgement.apply(candidates);
    }
}
