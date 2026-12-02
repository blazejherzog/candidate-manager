package com.candidate_manager.matching.infrastructure;

import com.candidate_manager.shared.directory.ConfirmedMatch;
import com.candidate_manager.shared.directory.MatchDirectory;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class MatchDirectoryRepository implements MatchDirectory {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    @Override
    public Optional<ConfirmedMatch> findConfirmedMatch(UUID matchId) {
        return jdbcTemplate.query("""
                        SELECT m.id, m.hiring_request_id, r.position_name, r.recruiter_user_id, m.candidate_id, c.user_id
                        FROM candidate_match m
                        JOIN matching_request r ON r.hiring_request_id = m.hiring_request_id
                        JOIN matching_candidate c ON c.candidate_id = m.candidate_id
                        WHERE m.id = :matchId AND m.status = 'RECRUITER_CONFIRMED' AND c.user_id IS NOT NULL
                          AND r.position_name IS NOT NULL
                        """, new MapSqlParameterSource("matchId", matchId),
                (row, rowNumber) -> new ConfirmedMatch(
                        row.getObject("id", UUID.class),
                        row.getObject("hiring_request_id", UUID.class),
                        row.getString("position_name"),
                        row.getObject("recruiter_user_id", UUID.class),
                        row.getObject("candidate_id", UUID.class),
                        row.getObject("user_id", UUID.class))).stream().findFirst();
    }
}
