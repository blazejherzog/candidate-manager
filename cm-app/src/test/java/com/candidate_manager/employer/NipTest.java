package com.candidate_manager.employer;

import com.candidate_manager.employer.domain.Nip;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class NipTest {

    @ParameterizedTest
    @ValueSource(strings = {"5260250274", "1234563218"})
    void acceptsNipWithCorrectCheckDigit(String nip) {
        assertThat(Nip.isValid(nip)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"5260250275", "1234567890", "526025027", "52602502741", "526-025-02-74", "abcdefghij"})
    void rejectsMalformedNipOrWrongCheckDigit(String nip) {
        assertThat(Nip.isValid(nip)).isFalse();
    }

    @RepeatedTest(20)
    void acceptsGeneratedTestNips() {
        assertThat(Nip.isValid(EmployerTestData.randomNip())).isTrue();
    }
}
