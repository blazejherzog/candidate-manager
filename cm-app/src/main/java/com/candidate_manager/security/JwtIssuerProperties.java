package com.candidate_manager.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "spring.security.oauth2.resourceserver.jwt")
public record JwtIssuerProperties(@NotBlank String issuerUri) {
}
