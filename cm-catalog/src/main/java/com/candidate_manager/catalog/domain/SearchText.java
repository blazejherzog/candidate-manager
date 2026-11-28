package com.candidate_manager.catalog.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class SearchText {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern WORD_SEPARATORS = Pattern.compile("[\\p{Punct}&&[^+#.]]+|\\s+");
    private static final Pattern REPEATED_SPACES = Pattern.compile(" {2,}");

    private SearchText() {
    }

    public static String normalize(String text) {
        String lowerCase = text.toLowerCase(Locale.ROOT).replace('ł', 'l');
        String withoutDiacritics = COMBINING_MARKS.matcher(Normalizer.normalize(lowerCase, Normalizer.Form.NFD)).replaceAll("");
        String separatedWords = WORD_SEPARATORS.matcher(withoutDiacritics).replaceAll(" ");
        return REPEATED_SPACES.matcher(separatedWords).replaceAll(" ").strip();
    }
}
