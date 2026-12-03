package com.candidate_manager.matching.infrastructure;

import com.candidate_manager.matching.domain.MatchingRanks;
import com.candidate_manager.shared.directory.MatchPreviewCounts;
import com.candidate_manager.shared.event.HiringRequestCriteria;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class MatchPreviewRepository {

    private static final String COUNT_MATCHING_CANDIDATES = """
            WITH request AS (
                SELECT CAST(:workMode AS VARCHAR(10)) AS work_mode,
                       CAST(:latitude AS DOUBLE PRECISION) AS latitude,
                       CAST(:longitude AS DOUBLE PRECISION) AS longitude,
                       CAST(:radiusKm AS INTEGER) AS radius_km,
                       CAST(:minEducationRank AS SMALLINT) AS min_education_rank,
                       CAST(:fieldOfStudyCodes AS VARCHAR(4)[]) AS field_of_study_codes,
                       CAST(:minExperienceRank AS SMALLINT) AS min_experience_rank,
                       CAST(:requiredSkillCount AS INTEGER) AS required_skill_count
            ),
            shared AS (
                SELECT candidate_skill.candidate_id, count(*) AS matched_skill_count
                FROM matching_candidate_skill candidate_skill
                WHERE candidate_skill.skill_id = ANY (CAST(:skillIds AS UUID[]))
                GROUP BY candidate_skill.candidate_id
            )
            SELECT count(*) AS with_skills,
                   count(*) FILTER (WHERE %1$s) AS with_location,
                   count(*) FILTER (WHERE %1$s AND %2$s) AS with_education,
                   count(*) FILTER (WHERE %1$s AND %2$s AND %3$s) AS with_experience
            FROM shared
            JOIN matching_candidate candidate ON candidate.candidate_id = shared.candidate_id
            CROSS JOIN request
            WHERE %4$s AND %5$s
            """.formatted(MatchingRules.LOCATION, MatchingRules.EDUCATION, MatchingRules.EXPERIENCE,
            MatchingRules.COMPLETE_PROFILE, MatchingRules.SKILL_SHARE);

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public MatchPreviewCounts countMatchingCandidates(HiringRequestCriteria criteria, int thresholdPercent) {
        return jdbcTemplate.queryForObject(COUNT_MATCHING_CANDIDATES, new MapSqlParameterSource()
                        .addValue("workMode", criteria.workMode() == null ? null : criteria.workMode().name())
                        .addValue("latitude", criteria.latitude())
                        .addValue("longitude", criteria.longitude())
                        .addValue("radiusKm", criteria.radiusKm())
                        .addValue("minEducationRank", MatchingRanks.educationRank(criteria.minEducationLevel()))
                        .addValue("fieldOfStudyCodes", criteria.fieldOfStudyCodes().stream().sorted().toArray(String[]::new))
                        .addValue("minExperienceRank", MatchingRanks.experienceRank(criteria.minExperience()))
                        .addValue("requiredSkillCount", criteria.skillIds().size())
                        .addValue("skillIds", criteria.skillIds().toArray(UUID[]::new))
                        .addValue("thresholdPercent", thresholdPercent),
                (row, rowNumber) -> new MatchPreviewCounts(row.getInt("with_skills"), row.getInt("with_location"),
                        row.getInt("with_education"), row.getInt("with_experience")));
    }
}
