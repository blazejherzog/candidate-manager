package com.candidate_manager.matching.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class MatchViewRepository {

    private static final RowMapper<RequestSnapshot> REQUEST = (row, rowNumber) -> new RequestSnapshot(
            row.getObject("hiring_request_id", UUID.class),
            row.getObject("recruiter_user_id", UUID.class),
            row.getString("position_name"),
            row.getString("description"),
            row.getString("work_mode"),
            row.getObject("city_id", Long.class),
            row.getObject("radius_km", Integer.class),
            row.getObject("min_education_rank", Integer.class),
            stringsOf(row.getArray("field_of_study_codes")),
            row.getObject("min_experience_rank", Integer.class),
            row.getObject("open_until", LocalDate.class),
            row.getBoolean("closed"));
    private static final RowMapper<CandidateSnapshot> CANDIDATE = (row, rowNumber) -> new CandidateSnapshot(
            row.getObject("candidate_id", UUID.class),
            row.getObject("user_id", UUID.class),
            row.getObject("city_id", Long.class),
            row.getBoolean("willing_to_relocate"),
            stringsOf(row.getArray("work_modes")),
            row.getObject("education_rank", Integer.class),
            row.getString("field_of_study_code"),
            row.getObject("experience_rank", Integer.class));

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public Map<UUID, RequestSnapshot> findRequests(Collection<UUID> hiringRequestIds) {
        if (hiringRequestIds.isEmpty()) {
            return Map.of();
        }
        return jdbcTemplate.query("SELECT * FROM matching_request WHERE hiring_request_id IN (:ids)",
                        new MapSqlParameterSource("ids", hiringRequestIds), REQUEST).stream()
                .collect(Collectors.toMap(RequestSnapshot::hiringRequestId, Function.identity()));
    }

    public Optional<RequestSnapshot> findRequest(UUID hiringRequestId) {
        return Optional.ofNullable(findRequests(List.of(hiringRequestId)).get(hiringRequestId));
    }

    public Optional<CandidateSnapshot> findCandidate(UUID candidateId) {
        return jdbcTemplate.query("SELECT * FROM matching_candidate WHERE candidate_id = :candidateId",
                new MapSqlParameterSource("candidateId", candidateId), CANDIDATE).stream().findFirst();
    }

    public Set<UUID> requestSkills(UUID hiringRequestId) {
        return Set.copyOf(jdbcTemplate.queryForList(
                "SELECT skill_id FROM matching_request_skill WHERE hiring_request_id = :id",
                new MapSqlParameterSource("id", hiringRequestId), UUID.class));
    }

    public Set<UUID> candidateSkills(UUID candidateId) {
        return Set.copyOf(jdbcTemplate.queryForList(
                "SELECT skill_id FROM matching_candidate_skill WHERE candidate_id = :id",
                new MapSqlParameterSource("id", candidateId), UUID.class));
    }

    private static List<String> stringsOf(Array array) throws SQLException {
        return array == null ? List.of() : List.of((String[]) array.getArray());
    }
}
