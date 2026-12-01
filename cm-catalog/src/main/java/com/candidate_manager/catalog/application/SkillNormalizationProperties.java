package com.candidate_manager.catalog.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "skill-normalization")
public record SkillNormalizationProperties(int batchSize, int maxAttempts, Duration claimDuration, int maxCandidates,
                                           int suggestionsPerPhrase) {
}
