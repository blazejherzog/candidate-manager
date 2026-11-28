package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.catalog.application.FieldOfStudy;
import com.candidate_manager.catalog.application.FieldOfStudyGroup;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class FieldOfStudyRepository {

    private final JdbcTemplate jdbcTemplate;

    public List<FieldOfStudyGroup> findAllGrouped() {
        Map<String, String> groupNames = new LinkedHashMap<>();
        Map<String, List<FieldOfStudy>> fieldsByGroup = new LinkedHashMap<>();
        jdbcTemplate.query("""
                SELECT field_of_study_group.code AS group_code, field_of_study_group.name AS group_name,
                       field_of_study.code, field_of_study.name
                FROM field_of_study
                JOIN field_of_study_group ON field_of_study_group.code = field_of_study.group_code
                ORDER BY field_of_study_group.code, field_of_study.code
                """, row -> {
            String groupCode = row.getString("group_code");
            groupNames.putIfAbsent(groupCode, row.getString("group_name"));
            fieldsByGroup.computeIfAbsent(groupCode, code -> new ArrayList<>())
                    .add(new FieldOfStudy(row.getString("code"), row.getString("name")));
        });
        return groupNames.entrySet().stream()
                .map(group -> new FieldOfStudyGroup(group.getKey(), group.getValue(), fieldsByGroup.get(group.getKey())))
                .toList();
    }
}
