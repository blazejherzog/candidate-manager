package com.candidate_manager.auth.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "registration.rate-limit")
public record RegistrationRateLimitProperties(int perClientAddress, int perEmail, int global) {
}
