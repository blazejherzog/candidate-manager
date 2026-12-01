package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogFieldOfStudy;
import com.candidate_manager.shared.directory.CatalogSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class CatalogDirectoryRepository {

    private static final String CUSTOM_SKILL_TYPE = "SKILL";
    private static final String SKILL_COLUMNS = "id, preferred_label, esco_uri, normalization_status, merged_into_skill_id";
    private static final String PROMOTED = "PROMOTED";
    private static final String PENDING = "PENDING";
    private static final RowMapper<CatalogSkill> SKILL = (row, rowNumber) -> new CatalogSkill(
            row.getObject("id", UUID.class),
            row.getString("preferred_label"),
            row.getString("esco_uri") != null || PROMOTED.equals(row.getString("normalization_status")),
            PENDING.equals(row.getString("normalization_status")),
            row.getObject("merged_into_skill_id", UUID.class));

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public List<CatalogSkill> findSkills(Collection<UUID> skillIds) {
        if (skillIds.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.query("SELECT " + SKILL_COLUMNS + " FROM skill WHERE id IN (:ids)",
                new MapSqlParameterSource("ids", skillIds), SKILL);
    }

    public Optional<CatalogSkill> findCatalogSkillLabelled(String searchLabel) {
        return jdbcTemplate.query("""
                        SELECT skill.id, skill.preferred_label, skill.esco_uri, skill.normalization_status,
                               skill.merged_into_skill_id
                        FROM skill_alias
                        JOIN skill ON skill.id = skill_alias.skill_id
                        WHERE skill_alias.search_label COLLATE "C" = :searchLabel
                        ORDER BY length(skill.preferred_label), skill.preferred_label
                        LIMIT 1
                        """, new MapSqlParameterSource("searchLabel", searchLabel), SKILL)
                .stream().findFirst();
    }

    public CatalogSkill findOrCreateCustomSkill(String label, String searchLabel) {
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID())
                .addValue("label", label)
                .addValue("skillType", CUSTOM_SKILL_TYPE)
                .addValue("searchLabel", searchLabel);
        jdbcTemplate.update("""
                INSERT INTO skill (id, preferred_label, skill_type, custom_search_label, normalization_status)
                VALUES (:id, :label, :skillType, :searchLabel, 'PENDING')
                ON CONFLICT (custom_search_label) DO NOTHING
                """, parameters);
        return jdbcTemplate.queryForObject(
                "SELECT " + SKILL_COLUMNS + " FROM skill WHERE custom_search_label = :searchLabel", parameters, SKILL);
    }

    public Optional<CatalogCity> findCity(long cityId) {
        return jdbcTemplate.query("""
                        SELECT id, name, municipality, county, voivodeship, latitude, longitude
                        FROM city WHERE id = :id
                        """, new MapSqlParameterSource("id", cityId), (row, rowNumber) -> new CatalogCity(
                        row.getLong("id"),
                        row.getString("name"),
                        row.getString("municipality"),
                        row.getString("county"),
                        row.getString("voivodeship"),
                        row.getDouble("latitude"),
                        row.getDouble("longitude")))
                .stream().findFirst();
    }

    public Optional<CatalogFieldOfStudy> findFieldOfStudy(String code) {
        return jdbcTemplate.query("SELECT code, name FROM field_of_study WHERE code = :code",
                        new MapSqlParameterSource("code", code),
                        (row, rowNumber) -> new CatalogFieldOfStudy(row.getString("code"), row.getString("name")))
                .stream().findFirst();
    }
}
