package com.candidate_manager.catalog.infrastructure;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class SkillNormalizationRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public List<CustomSkillToNormalize> claimPending(int batchSize, int maxAttempts, Instant now, Instant claimedUntil) {
        return jdbcTemplate.query("""
                        UPDATE skill SET normalization_claimed_until = :claimedUntil
                        WHERE id IN (
                            SELECT id FROM skill
                            WHERE normalization_status = 'PENDING'
                              AND normalization_attempts < :maxAttempts
                              AND (normalization_claimed_until IS NULL OR normalization_claimed_until < :now)
                            ORDER BY normalization_attempts, id
                            LIMIT :batchSize
                            FOR UPDATE SKIP LOCKED)
                        RETURNING id, preferred_label
                        """, new MapSqlParameterSource()
                        .addValue("claimedUntil", Timestamp.from(claimedUntil))
                        .addValue("maxAttempts", maxAttempts)
                        .addValue("now", Timestamp.from(now))
                        .addValue("batchSize", batchSize),
                (row, rowNumber) -> new CustomSkillToNormalize(row.getObject("id", UUID.class), row.getString("preferred_label")));
    }

    public boolean markMerged(UUID customSkillId, UUID catalogSkillId) {
        return jdbcTemplate.update("""
                UPDATE skill SET normalization_status = 'MERGED', merged_into_skill_id = :catalogSkillId,
                                 normalization_claimed_until = NULL
                WHERE id = :customSkillId AND normalization_status = 'PENDING'
                """, new MapSqlParameterSource()
                .addValue("customSkillId", customSkillId)
                .addValue("catalogSkillId", catalogSkillId)) == 1;
    }

    public boolean markPromoted(UUID customSkillId) {
        return finish(customSkillId, "PROMOTED");
    }

    public boolean markRejected(UUID customSkillId) {
        return finish(customSkillId, "REJECTED");
    }

    public void recordFailedAttempt(UUID customSkillId) {
        jdbcTemplate.update("""
                UPDATE skill SET normalization_attempts = normalization_attempts + 1, normalization_claimed_until = NULL
                WHERE id = :id AND normalization_status = 'PENDING'
                """, new MapSqlParameterSource("id", customSkillId));
    }

    public void addAlias(UUID skillId, String label, String searchLabel) {
        jdbcTemplate.update("""
                INSERT INTO skill_alias (skill_id, label, language, search_label)
                VALUES (:skillId, :label, 'pl', :searchLabel)
                ON CONFLICT DO NOTHING
                """, new MapSqlParameterSource()
                .addValue("skillId", skillId)
                .addValue("label", label)
                .addValue("searchLabel", searchLabel));
    }

    private boolean finish(UUID customSkillId, String status) {
        return jdbcTemplate.update("""
                UPDATE skill SET normalization_status = :status, normalization_claimed_until = NULL
                WHERE id = :id AND normalization_status = 'PENDING'
                """, new MapSqlParameterSource().addValue("id", customSkillId).addValue("status", status)) == 1;
    }

    public record CustomSkillToNormalize(UUID id, String label) {
    }
}
