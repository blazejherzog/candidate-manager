package com.candidate_manager.integration.registry;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties(prefix = "company-registry")
public record CompanyRegistryProperties(URI url) {
}
