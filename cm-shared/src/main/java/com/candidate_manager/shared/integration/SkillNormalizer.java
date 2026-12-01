package com.candidate_manager.shared.integration;

import java.util.List;

public interface SkillNormalizer {

    List<String> searchPhrasesFor(String customSkill);

    SkillJudgement judge(String customSkill, List<SkillCandidate> candidates);
}
