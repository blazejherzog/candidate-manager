package com.candidate_manager.matching.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class CandidateMatchRepository {

    private static final String ELIGIBILITY = """
            NOT request.closed
            AND request.open_until >= :today
            AND candidate.complete
            AND request.work_mode = ANY (candidate.work_modes)
            AND (request.work_mode = 'REMOTE'
                 OR candidate.willing_to_relocate
                 OR distance_km(request.latitude, request.longitude, candidate.latitude, candidate.longitude) <= request.radius_km)
            AND (request.min_education_rank IS NULL OR candidate.education_rank >= request.min_education_rank)
            AND (cardinality(request.field_of_study_codes) = 0 OR candidate.field_of_study_code = ANY (request.field_of_study_codes))
            AND (request.min_experience_rank IS NULL OR candidate.experience_rank >= request.min_experience_rank)
            AND shared.matched_skill_count * 100 >= request.required_skill_count * :thresholdPercent
            """;
    private static final String INSERT_MATCHES = """
            WITH inserted AS (
                INSERT INTO candidate_match (id, hiring_request_id, candidate_id, matched_skill_count,
                                             required_skill_count, status, created_at, version)
                SELECT gen_random_uuid(), request.hiring_request_id, candidate.candidate_id, shared.matched_skill_count,
                       request.required_skill_count, 'PROPOSED', :now, 0
                FROM (%s) shared
                JOIN matching_request request ON request.hiring_request_id = shared.hiring_request_id
                JOIN matching_candidate candidate ON candidate.candidate_id = shared.candidate_id
                WHERE %s
                ON CONFLICT (hiring_request_id, candidate_id) DO NOTHING
                RETURNING id, hiring_request_id, candidate_id
            )
            SELECT inserted.id, inserted.hiring_request_id, candidate.user_id AS candidate_user_id,
                   request.recruiter_user_id, request.position_name
            FROM inserted
            JOIN matching_candidate candidate ON candidate.candidate_id = inserted.candidate_id
            JOIN matching_request request ON request.hiring_request_id = inserted.hiring_request_id
            """;
    private static final RowMapper<NewMatch> NEW_MATCH = (row, rowNumber) -> new NewMatch(
            row.getObject("id", UUID.class),
            row.getObject("hiring_request_id", UUID.class),
            row.getObject("candidate_user_id", UUID.class),
            row.getObject("recruiter_user_id", UUID.class),
            row.getString("position_name"));
    private static final String SKILLS_SHARED_WITH_REQUEST = """
            SELECT request_skill.hiring_request_id, candidate_skill.candidate_id, count(*) AS matched_skill_count
            FROM matching_request_skill request_skill
            JOIN matching_candidate_skill candidate_skill ON candidate_skill.skill_id = request_skill.skill_id
            WHERE request_skill.hiring_request_id = :hiringRequestId
            GROUP BY request_skill.hiring_request_id, candidate_skill.candidate_id
            """;
    private static final String SKILLS_SHARED_WITH_CANDIDATE = """
            SELECT request_skill.hiring_request_id, candidate_skill.candidate_id, count(*) AS matched_skill_count
            FROM matching_candidate_skill candidate_skill
            JOIN matching_request_skill request_skill ON request_skill.skill_id = candidate_skill.skill_id
            WHERE candidate_skill.candidate_id = :candidateId
            GROUP BY request_skill.hiring_request_id, candidate_skill.candidate_id
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public List<NewMatch> matchCandidatesToRequest(UUID hiringRequestId, int thresholdPercent, LocalDate today, Instant now) {
        return jdbcTemplate.query(INSERT_MATCHES.formatted(SKILLS_SHARED_WITH_REQUEST, ELIGIBILITY),
                parameters(thresholdPercent, today, now).addValue("hiringRequestId", hiringRequestId), NEW_MATCH);
    }

    public List<NewMatch> matchRequestsToCandidate(UUID candidateId, int thresholdPercent, LocalDate today, Instant now) {
        return jdbcTemplate.query(INSERT_MATCHES.formatted(SKILLS_SHARED_WITH_CANDIDATE, ELIGIBILITY),
                parameters(thresholdPercent, today, now).addValue("candidateId", candidateId), NEW_MATCH);
    }

    public Map<UUID, Integer> countMatchesOfOwnedRequests(UUID recruiterUserId, Collection<UUID> hiringRequestIds) {
        return jdbcTemplate.query("""
                        SELECT request.hiring_request_id, count(candidate_match.id) AS matched_candidates
                        FROM matching_request request
                        LEFT JOIN candidate_match ON candidate_match.hiring_request_id = request.hiring_request_id
                        WHERE request.recruiter_user_id = :recruiterUserId AND request.hiring_request_id IN (:hiringRequestIds)
                        GROUP BY request.hiring_request_id
                        """, new MapSqlParameterSource()
                        .addValue("recruiterUserId", recruiterUserId)
                        .addValue("hiringRequestIds", hiringRequestIds),
                (row, rowNumber) -> Map.entry(row.getObject("hiring_request_id", UUID.class), row.getInt("matched_candidates")))
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static MapSqlParameterSource parameters(int thresholdPercent, LocalDate today, Instant now) {
        return new MapSqlParameterSource()
                .addValue("thresholdPercent", thresholdPercent)
                .addValue("today", today)
                .addValue("now", Timestamp.from(now));
    }
}
