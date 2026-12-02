package com.candidate_manager.employer.application;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class EmailDomainMatchTest {

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "ewa@acme.pl, https://www.acme.pl, true",
            "ewa@kadry.acme.pl, https://acme.pl/kariera, true",
            "ewa@ACME.PL, https://Acme.pl, true",
            "ewa@gmail.com, https://acme.pl, false",
            "ewa@notacme.pl, https://acme.pl, false",
            "ewa@acme.pl, null, false",
            "ewa@acme.pl, https://, false"})
    void comparesEmailDomainWithWebsite(String email, String website, boolean matches) {
        assertThat(AdminEmployerService.emailDomainMatchesWebsite(email, website)).isEqualTo(matches);
    }
}
