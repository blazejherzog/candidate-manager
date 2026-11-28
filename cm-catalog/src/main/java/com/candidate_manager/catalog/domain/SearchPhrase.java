package com.candidate_manager.catalog.domain;

import java.util.Optional;

public record SearchPhrase(String text) {

    public static final int MIN_FRAGMENT_LENGTH = 3;
    private static final String HIGHEST_CHARACTER = "￿";

    public static Optional<SearchPhrase> of(String keyword) {
        String normalized = SearchText.normalize(keyword);
        return normalized.isEmpty() ? Optional.empty() : Optional.of(new SearchPhrase(normalized));
    }

    public boolean matchesOnlyPrefixes() {
        return text.length() < MIN_FRAGMENT_LENGTH;
    }

    public String prefixUpperBound() {
        return text + HIGHEST_CHARACTER;
    }

    public String prefixPattern() {
        return escapedForLike() + "%";
    }

    public String wordPrefixPattern() {
        return "% " + escapedForLike() + "%";
    }

    public String containingPattern() {
        return "%" + escapedForLike() + "%";
    }

    private String escapedForLike() {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
