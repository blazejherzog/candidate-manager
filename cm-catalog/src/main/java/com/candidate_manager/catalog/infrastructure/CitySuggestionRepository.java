package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.catalog.application.CitySuggestion;
import com.candidate_manager.catalog.domain.SearchPhrase;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
@RequiredArgsConstructor
public class CitySuggestionRepository {

    private static final String SEARCH_COLUMN = "search_name";
    private static final String SUGGESTIONS = """
            SELECT id, name, municipality, county, voivodeship
            FROM city
            WHERE %s
            ORDER BY %s, population DESC, name, id
            LIMIT :size
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public List<CitySuggestion> findSuggestions(SearchPhrase phrase, int size) {
        String sql = SUGGESTIONS.formatted(SuggestionQuery.matchCondition(phrase, SEARCH_COLUMN),
                SuggestionQuery.matchRank(SEARCH_COLUMN));
        return jdbcTemplate.query(sql, SuggestionQuery.parameters(phrase, size), (row, rowNumber) -> new CitySuggestion(
                row.getLong("id"),
                row.getString("name"),
                row.getString("municipality"),
                row.getString("county"),
                row.getString("voivodeship")));
    }
}
