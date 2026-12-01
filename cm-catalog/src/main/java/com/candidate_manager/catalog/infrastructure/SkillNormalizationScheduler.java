package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.catalog.application.SkillNormalizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnExpression("${skill-normalization.enabled:true} and !'${anthropic.api-key:}'.isBlank()")
class SkillNormalizationScheduler {

    private final SkillNormalizationService skillNormalizationService;

    @Scheduled(fixedDelayString = "${skill-normalization.fixed-delay}")
    void run() {
        skillNormalizationService.normalizePendingSkills();
    }
}
