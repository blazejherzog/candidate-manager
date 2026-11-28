package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.catalog.domain.SearchText;
import com.fasterxml.jackson.databind.MappingIterator;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.csv.CsvSchema;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

@Component
public class SkillCatalogImport implements JavaMigration {

    private static final String POLISH_SOURCE = "catalog/esco/skills_pl.csv.gz";
    private static final String ENGLISH_SOURCE = "catalog/esco/skills_en.csv.gz";
    private static final String POLISH = "pl";
    private static final String ENGLISH = "en";
    private static final String RELEASED = "released";
    private static final String KNOWLEDGE = "knowledge";
    private static final String LABEL_SEPARATOR = "\n";

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("5");
    }

    @Override
    public String getDescription() {
        return "import ESCO skills";
    }

    @Override
    public Integer getChecksum() {
        return CatalogResource.checksumOf(POLISH_SOURCE, ENGLISH_SOURCE);
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context context) throws Exception {
        Map<String, EscoSkill> skills = new LinkedHashMap<>();
        readReleasedSkills(POLISH_SOURCE, concept -> skills.put(concept.uri(), EscoSkill.from(concept, POLISH)));
        readReleasedSkills(ENGLISH_SOURCE, concept -> {
            EscoSkill skill = skills.computeIfAbsent(concept.uri(), uri -> EscoSkill.from(concept, ENGLISH));
            skill.addLabels(concept, ENGLISH);
        });

        CopyRows skillRows = new CopyRows("skill", "id", "esco_uri", "preferred_label", "skill_type");
        CopyRows aliasRows = new CopyRows("skill_alias", "skill_id", "label", "language", "search_label");
        skills.values().forEach(skill -> {
            skillRows.add(skill.id(), skill.uri(), skill.preferredLabel(), skill.type());
            skill.aliases().forEach(alias -> aliasRows.add(skill.id(), alias.label(), alias.language(), alias.searchLabel()));
        });
        skillRows.copyInto(context.getConnection());
        aliasRows.copyInto(context.getConnection());
    }

    private static void readReleasedSkills(String source, Consumer<EscoConcept> consumer) throws IOException {
        CsvMapper mapper = new CsvMapper();
        try (BufferedReader reader = CatalogResource.openGzipped(source);
             MappingIterator<Map<String, String>> rows = mapper.readerForMapOf(String.class)
                     .with(CsvSchema.emptySchema().withHeader())
                     .readValues(reader)) {
            while (rows.hasNext()) {
                EscoConcept concept = EscoConcept.from(rows.next());
                if (concept.isReleased() && !concept.preferredLabel().isBlank()) {
                    consumer.accept(concept);
                }
            }
        }
    }

    private record EscoConcept(String uri, String skillType, String status, String preferredLabel, List<String> alternativeLabels) {

        static EscoConcept from(Map<String, String> row) {
            return new EscoConcept(
                    row.get("conceptUri"),
                    row.getOrDefault("skillType", ""),
                    row.getOrDefault("status", ""),
                    row.getOrDefault("preferredLabel", "").strip(),
                    Stream.of(row.getOrDefault("altLabels", "").split(LABEL_SEPARATOR))
                            .map(String::strip)
                            .filter(label -> !label.isEmpty())
                            .toList());
        }

        boolean isReleased() {
            return RELEASED.equals(status);
        }
    }

    private record Alias(String label, String language, String searchLabel) {
    }

    private record EscoSkill(UUID id, String uri, String preferredLabel, String type, List<Alias> aliases, Set<String> searchLabels) {

        static EscoSkill from(EscoConcept concept, String language) {
            UUID id = UUID.nameUUIDFromBytes(concept.uri().getBytes(StandardCharsets.UTF_8));
            String type = KNOWLEDGE.equals(concept.skillType()) ? "KNOWLEDGE" : "SKILL";
            EscoSkill skill = new EscoSkill(id, concept.uri(), concept.preferredLabel(), type, new ArrayList<>(), new HashSet<>());
            if (POLISH.equals(language)) {
                skill.addLabels(concept, language);
            }
            return skill;
        }

        void addLabels(EscoConcept concept, String language) {
            addAlias(concept.preferredLabel(), language);
            concept.alternativeLabels().forEach(label -> addAlias(label, language));
        }

        private void addAlias(String label, String language) {
            String searchLabel = SearchText.normalize(label);
            if (!searchLabel.isEmpty() && searchLabels.add(searchLabel)) {
                aliases.add(new Alias(label, language, searchLabel));
            }
        }
    }
}
