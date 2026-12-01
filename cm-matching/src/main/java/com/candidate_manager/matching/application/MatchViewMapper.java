package com.candidate_manager.matching.application;

import com.candidate_manager.matching.application.MatchViews.MatchCity;
import com.candidate_manager.matching.application.MatchViews.MatchFieldOfStudy;
import com.candidate_manager.matching.application.MatchViews.MatchSkill;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.directory.CatalogSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.text.Collator;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class MatchViewMapper {

    private static final Collator POLISH_ORDER = Collator.getInstance(Locale.forLanguageTag("pl"));

    private final CatalogDirectory catalogDirectory;

    MatchCity cityOf(Long cityId) {
        if (cityId == null) {
            return null;
        }
        return catalogDirectory.findCity(cityId)
                .map(city -> new MatchCity(city.id(), city.name(), city.municipality(), city.county(), city.voivodeship()))
                .orElse(null);
    }

    String cityNameOf(Long cityId) {
        MatchCity city = cityOf(cityId);
        return city == null ? null : city.name();
    }

    List<MatchSkill> skillsOf(Collection<UUID> skillIds, Set<UUID> sharedSkillIds) {
        return catalogDirectory.findSkills(skillIds).values().stream()
                .sorted(Comparator.comparing((CatalogSkill skill) -> !sharedSkillIds.contains(skill.id()))
                        .thenComparing(CatalogSkill::label, POLISH_ORDER))
                .map(skill -> new MatchSkill(skill.id(), skill.label(), sharedSkillIds.contains(skill.id())))
                .toList();
    }

    MatchFieldOfStudy fieldOfStudyOf(String code) {
        if (code == null) {
            return null;
        }
        return catalogDirectory.findFieldOfStudy(code)
                .map(field -> new MatchFieldOfStudy(field.code(), field.name()))
                .orElse(null);
    }

    List<MatchFieldOfStudy> fieldsOfStudyOf(Collection<String> codes) {
        return codes.stream().sorted().map(this::fieldOfStudyOf).filter(Objects::nonNull).toList();
    }
}
