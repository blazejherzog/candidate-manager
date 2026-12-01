package com.candidate_manager.integration.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "anthropic")
public record ClaudeProperties(String apiKey, String skillNormalizationModel) {

    @Override
    public String toString() {
        return "ClaudeProperties[skillNormalizationModel=%s]".formatted(skillNormalizationModel);
    }
}
