package com.candidate_manager.shared.integration;

import java.util.UUID;

public record SkillJudgement(SkillVerdict verdict, UUID candidateSkillId) {

    public static SkillJudgement sameAs(UUID candidateSkillId) {
        return new SkillJudgement(SkillVerdict.SAME_AS_CANDIDATE, candidateSkillId);
    }

    public static SkillJudgement newSkill() {
        return new SkillJudgement(SkillVerdict.NEW_SKILL, null);
    }

    public static SkillJudgement notASkill() {
        return new SkillJudgement(SkillVerdict.NOT_A_SKILL, null);
    }
}
