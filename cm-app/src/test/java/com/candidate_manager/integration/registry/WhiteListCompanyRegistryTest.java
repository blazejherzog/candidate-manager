package com.candidate_manager.integration.registry;

import com.candidate_manager.shared.integration.CompanyRegistryLookup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WhiteListCompanyRegistryTest {

    private static final String LOOKUP_URL = "https://registry.example.com/api/search/nip/5260250274?date=2026-12-02";

    private MockRestServiceServer server;
    private WhiteListCompanyRegistry registry;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        registry = new WhiteListCompanyRegistry(builder, new CompanyRegistryProperties(URI.create("https://registry.example.com")),
                Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneId.of("Europe/Warsaw")));
    }

    @Test
    void readsNameVatStatusAndSeatAddress() {
        server.expect(requestTo(LOOKUP_URL)).andRespond(withSuccess("""
                {"result": {"subject": {"name": "MINISTERSTWO FINANSÓW", "nip": "5260250274", "statusVat": "Czynny",
                 "residenceAddress": "ŚWIĘTOKRZYSKA 12, 00-916 WARSZAWA", "workingAddress": null}, "requestId": "abc"}}
                """, MediaType.APPLICATION_JSON));

        assertThat(registry.lookup("5260250274"))
                .isEqualTo(CompanyRegistryLookup.found("MINISTERSTWO FINANSÓW", "Czynny", "ŚWIĘTOKRZYSKA 12, 00-916 WARSZAWA"));
    }

    @Test
    void treatsMissingSubjectAndRejectedNipAsNotFound() {
        server.expect(requestTo(LOOKUP_URL)).andRespond(withSuccess("{\"result\": {\"subject\": null, \"requestId\": \"abc\"}}",
                MediaType.APPLICATION_JSON));
        server.expect(requestTo(LOOKUP_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                .body("{\"message\": \"Nieprawidłowy NIP.\", \"code\": \"WL-115\"}"));

        assertThat(registry.lookup("5260250274")).isEqualTo(CompanyRegistryLookup.notFound());
        assertThat(registry.lookup("5260250274")).isEqualTo(CompanyRegistryLookup.notFound());
    }

    @Test
    void reportsRegistryFailureAsUnavailable() {
        server.expect(requestTo(LOOKUP_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(LOOKUP_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(registry.lookup("5260250274")).isEqualTo(CompanyRegistryLookup.unavailable());
        assertThat(registry.lookup("5260250274")).isEqualTo(CompanyRegistryLookup.unavailable());
    }
}
