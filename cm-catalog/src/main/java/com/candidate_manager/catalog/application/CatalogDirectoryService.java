package com.candidate_manager.catalog.application;

import com.candidate_manager.catalog.domain.SearchText;
import com.candidate_manager.catalog.infrastructure.CatalogDirectoryRepository;
import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.directory.CatalogFieldOfStudy;
import com.candidate_manager.shared.directory.CatalogSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class CatalogDirectoryService implements CatalogDirectory {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final CatalogDirectoryRepository catalogDirectoryRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, CatalogSkill> findSkills(Collection<UUID> skillIds) {
        return catalogDirectoryRepository.findSkills(skillIds).stream()
                .collect(Collectors.toMap(CatalogSkill::id, Function.identity()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CatalogSkill resolveCustomSkill(String label) {
        String displayedLabel = WHITESPACE.matcher(label.strip()).replaceAll(" ");
        String searchLabel = SearchText.normalize(displayedLabel);
        if (searchLabel.isEmpty()) {
            throw new IllegalArgumentException("A custom skill needs letters or digits");
        }
        return catalogDirectoryRepository.findCatalogSkillLabelled(searchLabel)
                .orElseGet(() -> catalogDirectoryRepository.findOrCreateCustomSkill(displayedLabel, searchLabel));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogCity> findCity(long cityId) {
        return catalogDirectoryRepository.findCity(cityId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CatalogFieldOfStudy> findFieldOfStudy(String code) {
        return catalogDirectoryRepository.findFieldOfStudy(code);
    }
}
