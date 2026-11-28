package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.catalog.domain.SearchPhrase;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

final class SuggestionQuery {

    private static final String PREFIX_CONDITION = """
            %1$s COLLATE "C" >= :phrase AND %1$s COLLATE "C" < :prefixUpperBound""";
    private static final String CONTAINING_CONDITION = "%1$s LIKE :containingPattern";
    private static final String MATCH_RANK = """
            CASE WHEN %1$s = :phrase THEN 0
                 WHEN %1$s LIKE :prefixPattern THEN 1
                 WHEN %1$s LIKE :wordPrefixPattern THEN 2
                 ELSE 3 END""";

    private SuggestionQuery() {
    }

    static String matchCondition(SearchPhrase phrase, String searchColumn) {
        return (phrase.matchesOnlyPrefixes() ? PREFIX_CONDITION : CONTAINING_CONDITION).formatted(searchColumn);
    }

    static String matchRank(String searchColumn) {
        return MATCH_RANK.formatted(searchColumn);
    }

    static MapSqlParameterSource parameters(SearchPhrase phrase, int size) {
        return new MapSqlParameterSource()
                .addValue("phrase", phrase.text())
                .addValue("prefixUpperBound", phrase.prefixUpperBound())
                .addValue("prefixPattern", phrase.prefixPattern())
                .addValue("wordPrefixPattern", phrase.wordPrefixPattern())
                .addValue("containingPattern", phrase.containingPattern())
                .addValue("size", size);
    }
}
