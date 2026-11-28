package com.candidate_manager.catalog.web;

import com.candidate_manager.catalog.application.CatalogService;
import com.candidate_manager.catalog.application.CitySuggestion;
import com.candidate_manager.catalog.application.FieldOfStudyGroup;
import com.candidate_manager.catalog.application.SkillSuggestion;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/catalog")
@RequiredArgsConstructor
public class CatalogController {

    static final int MAX_KEYWORD_LENGTH = 100;
    static final int MAX_SUGGESTIONS = 20;
    private static final String DEFAULT_SUGGESTIONS = "10";

    private final CatalogService catalogService;

    @GetMapping("/skills")
    public List<SkillSuggestion> suggestSkills(
            @RequestParam @NotBlank @Size(max = MAX_KEYWORD_LENGTH) String keyword,
            @RequestParam(defaultValue = DEFAULT_SUGGESTIONS) @Min(1) @Max(MAX_SUGGESTIONS) int size) {
        return catalogService.suggestSkills(keyword, size);
    }

    @GetMapping("/cities")
    public List<CitySuggestion> suggestCities(
            @RequestParam @NotBlank @Size(max = MAX_KEYWORD_LENGTH) String keyword,
            @RequestParam(defaultValue = DEFAULT_SUGGESTIONS) @Min(1) @Max(MAX_SUGGESTIONS) int size) {
        return catalogService.suggestCities(keyword, size);
    }

    @GetMapping("/fields-of-study")
    public List<FieldOfStudyGroup> findFieldsOfStudy() {
        return catalogService.findFieldsOfStudy();
    }
}
