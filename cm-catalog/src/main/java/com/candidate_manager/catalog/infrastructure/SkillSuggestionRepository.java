package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.catalog.application.SkillSuggestion;
import com.candidate_manager.catalog.domain.SearchPhrase;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class SkillSuggestionRepository {

    private static final String SEARCH_COLUMN = "search_label";
    private static final String SUGGESTIONS = """
            SELECT skill.id, skill.preferred_label, best_alias.label
            FROM (SELECT DISTINCT ON (skill_id) skill_id, label, match_rank, length(search_label) AS label_length
                  FROM (SELECT skill_id, label, search_label, %s AS match_rank
                        FROM skill_alias
                        WHERE %s) matching_alias
                  ORDER BY skill_id, match_rank, length(search_label)) best_alias
            JOIN skill ON skill.id = best_alias.skill_id
            ORDER BY best_alias.match_rank, best_alias.label_length, skill.preferred_label
            LIMIT :size
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public List<SkillSuggestion> findSuggestions(SearchPhrase phrase, int size) {
        String sql = SUGGESTIONS.formatted(SuggestionQuery.matchRank(SEARCH_COLUMN),
                SuggestionQuery.matchCondition(phrase, SEARCH_COLUMN));
        return jdbcTemplate.query(sql, SuggestionQuery.parameters(phrase, size), (row, rowNumber) ->
                SkillSuggestion.of(row.getObject("id", UUID.class), row.getString("preferred_label"), row.getString("label")));
    }
}
