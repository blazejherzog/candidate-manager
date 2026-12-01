package com.candidate_manager.matching.infrastructure;

import com.candidate_manager.matching.domain.MatchingRanks;
import com.candidate_manager.shared.event.CandidateProfileChangedEvent;
import com.candidate_manager.shared.event.HiringRequestCriteria;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class MatchingProjectionRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public boolean saveCandidateIfNewer(CandidateProfileChangedEvent profile, Instant now) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("candidateId", profile.candidateId())
                .addValue("profileVersion", profile.profileVersion())
                .addValue("complete", profile.complete())
                .addValue("latitude", profile.latitude())
                .addValue("longitude", profile.longitude())
                .addValue("willingToRelocate", profile.willingToRelocate())
                .addValue("workModes", profile.workModes().stream().map(Enum::name).sorted().toArray(String[]::new))
                .addValue("educationRank", MatchingRanks.educationRank(profile.educationLevel()))
                .addValue("fieldOfStudyCode", profile.fieldOfStudyCode())
                .addValue("experienceRank", MatchingRanks.experienceRank(profile.experience()))
                .addValue("updatedAt", Timestamp.from(now))
                .addValue("userId", profile.userId())
                .addValue("cityId", profile.cityId());
        boolean saved = jdbcTemplate.update("""
                INSERT INTO matching_candidate (candidate_id, profile_version, complete, latitude, longitude,
                                                willing_to_relocate, work_modes, education_rank, field_of_study_code,
                                                experience_rank, updated_at, user_id, city_id)
                VALUES (:candidateId, :profileVersion, :complete, :latitude, :longitude, :willingToRelocate,
                        :workModes, :educationRank, :fieldOfStudyCode, :experienceRank, :updatedAt, :userId, :cityId)
                ON CONFLICT (candidate_id) DO UPDATE SET
                    profile_version = EXCLUDED.profile_version,
                    complete = EXCLUDED.complete,
                    latitude = EXCLUDED.latitude,
                    longitude = EXCLUDED.longitude,
                    willing_to_relocate = EXCLUDED.willing_to_relocate,
                    work_modes = EXCLUDED.work_modes,
                    education_rank = EXCLUDED.education_rank,
                    field_of_study_code = EXCLUDED.field_of_study_code,
                    experience_rank = EXCLUDED.experience_rank,
                    updated_at = EXCLUDED.updated_at,
                    user_id = EXCLUDED.user_id,
                    city_id = EXCLUDED.city_id
                WHERE matching_candidate.profile_version < EXCLUDED.profile_version
                """, parameters) == 1;
        if (saved) {
            jdbcTemplate.update("DELETE FROM matching_candidate_skill WHERE candidate_id = :candidateId", parameters);
            insertSkills("matching_candidate_skill", "candidate_id", profile.candidateId(), profile.skillIds());
        }
        return saved;
    }

    public boolean savePublishedRequest(HiringRequestCriteria criteria) {
        boolean saved = jdbcTemplate.update(requestUpsert("ON CONFLICT (hiring_request_id) DO NOTHING"),
                requestParameters(criteria, false)) == 1;
        if (saved) {
            insertSkills("matching_request_skill", "hiring_request_id", criteria.hiringRequestId(), criteria.skillIds());
        }
        return saved;
    }

    public void saveClosedRequest(HiringRequestCriteria criteria) {
        jdbcTemplate.update(requestUpsert("ON CONFLICT (hiring_request_id) DO UPDATE SET closed = TRUE"),
                requestParameters(criteria, true));
        insertSkills("matching_request_skill", "hiring_request_id", criteria.hiringRequestId(), criteria.skillIds());
    }

    public MergedSkillOwners replaceMergedSkill(UUID customSkillId, UUID catalogSkillId) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("customSkillId", customSkillId)
                .addValue("catalogSkillId", catalogSkillId);
        List<UUID> candidateIds = jdbcTemplate.queryForList(
                "SELECT candidate_id FROM matching_candidate_skill WHERE skill_id = :customSkillId", parameters, UUID.class);
        List<UUID> hiringRequestIds = jdbcTemplate.queryForList(
                "SELECT hiring_request_id FROM matching_request_skill WHERE skill_id = :customSkillId", parameters, UUID.class);
        jdbcTemplate.update("""
                INSERT INTO matching_candidate_skill (candidate_id, skill_id)
                SELECT candidate_id, :catalogSkillId FROM matching_candidate_skill WHERE skill_id = :customSkillId
                ON CONFLICT DO NOTHING
                """, parameters);
        jdbcTemplate.update("DELETE FROM matching_candidate_skill WHERE skill_id = :customSkillId", parameters);
        jdbcTemplate.update("""
                INSERT INTO matching_request_skill (hiring_request_id, skill_id)
                SELECT hiring_request_id, :catalogSkillId FROM matching_request_skill WHERE skill_id = :customSkillId
                ON CONFLICT DO NOTHING
                """, parameters);
        jdbcTemplate.update("DELETE FROM matching_request_skill WHERE skill_id = :customSkillId", parameters);
        if (!hiringRequestIds.isEmpty()) {
            jdbcTemplate.update("""
                    UPDATE matching_request SET required_skill_count = (
                        SELECT count(*) FROM matching_request_skill WHERE matching_request_skill.hiring_request_id = matching_request.hiring_request_id)
                    WHERE hiring_request_id IN (:hiringRequestIds)
                    """, new MapSqlParameterSource("hiringRequestIds", hiringRequestIds));
        }
        return new MergedSkillOwners(candidateIds, hiringRequestIds);
    }

    public record MergedSkillOwners(List<UUID> candidateIds, List<UUID> hiringRequestIds) {
    }

    private void insertSkills(String table, String ownerColumn, UUID ownerId, Collection<UUID> skillIds) {
        jdbcTemplate.update("""
                INSERT INTO %s (%s, skill_id)
                SELECT :ownerId, unnest(CAST(:skillIds AS uuid[]))
                ON CONFLICT DO NOTHING
                """.formatted(table, ownerColumn), new MapSqlParameterSource()
                .addValue("ownerId", ownerId)
                .addValue("skillIds", skillIds.toArray(UUID[]::new)));
    }

    private static String requestUpsert(String conflictClause) {
        return """
                INSERT INTO matching_request (hiring_request_id, recruiter_user_id, work_mode, latitude, longitude,
                                              radius_km, min_education_rank, field_of_study_codes, min_experience_rank,
                                              required_skill_count, published_at, open_until, closed, position_name,
                                              description, city_id)
                VALUES (:hiringRequestId, :recruiterUserId, :workMode, :latitude, :longitude, :radiusKm,
                        :minEducationRank, :fieldOfStudyCodes, :minExperienceRank, :requiredSkillCount, :publishedAt,
                        :openUntil, :closed, :positionName, :description, :cityId)
                """ + conflictClause;
    }

    private static MapSqlParameterSource requestParameters(HiringRequestCriteria criteria, boolean closed) {
        return new MapSqlParameterSource()
                .addValue("hiringRequestId", criteria.hiringRequestId())
                .addValue("recruiterUserId", criteria.recruiterUserId())
                .addValue("workMode", criteria.workMode().name())
                .addValue("latitude", criteria.latitude())
                .addValue("longitude", criteria.longitude())
                .addValue("radiusKm", criteria.radiusKm())
                .addValue("minEducationRank", MatchingRanks.educationRank(criteria.minEducationLevel()))
                .addValue("fieldOfStudyCodes", criteria.fieldOfStudyCodes().stream().sorted().toArray(String[]::new))
                .addValue("minExperienceRank", MatchingRanks.experienceRank(criteria.minExperience()))
                .addValue("requiredSkillCount", criteria.skillIds().size())
                .addValue("publishedAt", Timestamp.from(criteria.publishedAt()))
                .addValue("openUntil", criteria.openUntil())
                .addValue("closed", closed)
                .addValue("positionName", criteria.positionName())
                .addValue("description", criteria.description())
                .addValue("cityId", criteria.cityId());
    }
}
