package com.candidate_manager.integration.registry;

import com.candidate_manager.shared.integration.CompanyRegistry;
import com.candidate_manager.shared.integration.CompanyRegistryLookup;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Clock;
import java.time.LocalDate;

@Slf4j
@Component
class WhiteListCompanyRegistry implements CompanyRegistry {

    private final RestClient restClient;
    private final CompanyRegistryProperties properties;
    private final Clock businessClock;

    WhiteListCompanyRegistry(RestClient.Builder restClientBuilder, CompanyRegistryProperties properties, Clock businessClock) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
        this.businessClock = businessClock;
    }

    @Override
    public CompanyRegistryLookup lookup(String nip) {
        try {
            JsonNode response = restClient.get()
                    .uri(UriComponentsBuilder.fromUri(properties.url())
                            .path("/api/search/nip/{nip}")
                            .queryParam("date", LocalDate.now(businessClock))
                            .buildAndExpand(nip)
                            .toUri())
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode subject = response == null ? null : response.path("result").path("subject");
            if (subject == null || subject.isMissingNode() || subject.isNull()) {
                return CompanyRegistryLookup.notFound();
            }
            return CompanyRegistryLookup.found(subject.path("name").asText(null), subject.path("statusVat").asText(null),
                    addressOf(subject));
        } catch (HttpClientErrorException.BadRequest rejected) {
            log.info("Company registry rejected the NIP: {}", rejected.getResponseBodyAsString());
            return CompanyRegistryLookup.notFound();
        } catch (RestClientException failure) {
            log.warn("Company registry is unavailable: {}", failure.getMessage());
            return CompanyRegistryLookup.unavailable();
        }
    }

    private static String addressOf(JsonNode subject) {
        String residence = subject.path("residenceAddress").asText(null);
        return residence != null ? residence : subject.path("workingAddress").asText(null);
    }
}
