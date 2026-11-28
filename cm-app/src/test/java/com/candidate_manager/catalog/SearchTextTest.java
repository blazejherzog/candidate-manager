package com.candidate_manager.catalog;

import com.candidate_manager.catalog.domain.SearchPhrase;
import com.candidate_manager.catalog.domain.SearchText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SearchTextTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Łódź|lodz",
            "  Zielona   GÓRA |zielona gora",
            "Bielsko-Biała|bielsko biala",
            "Java (programowanie komputerowe)|java programowanie komputerowe",
            "C++|c++",
            "C#|c#",
            "Node.js|node.js"})
    void normalizesTextForSearching(String text, String expected) {
        assertThat(SearchText.normalize(text)).isEqualTo(expected);
    }

    @Test
    void escapesLikeWildcardsThatSurviveNormalization() {
        assertThat(SearchPhrase.of("a\\b").orElseThrow().containingPattern()).isEqualTo("%a b%");
        assertThat(SearchPhrase.of("100%").orElseThrow().containingPattern()).isEqualTo("%100%");
        assertThat(SearchPhrase.of("%_%")).isEmpty();
    }
}
