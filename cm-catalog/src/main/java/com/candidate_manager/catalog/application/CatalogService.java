package com.candidate_manager.catalog.application;

import com.candidate_manager.catalog.domain.SearchPhrase;
import com.candidate_manager.catalog.infrastructure.CitySuggestionRepository;
import com.candidate_manager.catalog.infrastructure.FieldOfStudyRepository;
import com.candidate_manager.catalog.infrastructure.SkillSuggestionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CatalogService {

    private static final int SUGGESTION_TIMEOUT_SECONDS = 3;

    private final SkillSuggestionRepository skillSuggestionRepository;
    private final CitySuggestionRepository citySuggestionRepository;
    private final FieldOfStudyRepository fieldOfStudyRepository;

    @Transactional(readOnly = true, timeout = SUGGESTION_TIMEOUT_SECONDS)
    public List<SkillSuggestion> suggestSkills(String keyword, int size) {
        return SearchPhrase.of(keyword)
                .map(phrase -> skillSuggestionRepository.findSuggestions(phrase, size))
                .orElse(List.of());
    }

    @Transactional(readOnly = true, timeout = SUGGESTION_TIMEOUT_SECONDS)
    public List<CitySuggestion> suggestCities(String keyword, int size) {
        return SearchPhrase.of(keyword)
                .map(phrase -> citySuggestionRepository.findSuggestions(phrase, size))
                .orElse(List.of());
    }

    @Transactional(readOnly = true)
    public List<FieldOfStudyGroup> findFieldsOfStudy() {
        return fieldOfStudyRepository.findAllGrouped();
    }
}
