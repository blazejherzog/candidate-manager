package com.candidate_manager.hiring.application;

import com.candidate_manager.hiring.domain.HiringRequest;
import com.candidate_manager.shared.directory.CatalogCity;
import com.candidate_manager.shared.directory.CatalogDirectory;
import com.candidate_manager.shared.directory.CatalogSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.text.Collator;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
class HiringRequestMapper {

    private static final Collator POLISH_ORDER = Collator.getInstance(Locale.forLanguageTag("pl"));

    private final CatalogDirectory catalogDirectory;

    HiringRequestDetails toDetails(HiringRequest request, LocalDate today) {
        return new HiringRequestDetails(
                request.getId(),
                request.getPositionName(),
                request.getDescription(),
                skillsOf(request),
                request.getWorkMode(),
                request.getCityId() == null ? null : cityOf(request.getCityId()),
                request.getRadiusKm(),
                request.getMinEducationLevel(),
                fieldsOfStudyOf(request),
                request.getMinExperience(),
                request.stateOn(today),
                request.getPublishedAt(),
                request.getOpenUntil(),
                request.getClosedAt(),
                request.getCreatedAt(),
                request.getUpdatedAt(),
                request.getVersion());
    }

    List<HiringRequestSummary> toSummaries(List<HiringRequest> requests, LocalDate today) {
        Map<Long, String> cityNames = requests.stream()
                .map(HiringRequest::getCityId)
                .filter(Objects::nonNull)
                .distinct()
                .map(catalogDirectory::findCity)
                .flatMap(Optional::stream)
                .collect(Collectors.toMap(CatalogCity::id, CatalogCity::name));
        return requests.stream()
                .map(request -> new HiringRequestSummary(
                        request.getId(),
                        request.getPositionName(),
                        request.stateOn(today),
                        request.getWorkMode(),
                        request.getCityId() == null ? null : cityNames.get(request.getCityId()),
                        request.getSkillIds().size(),
                        request.getPublishedAt(),
                        request.getOpenUntil(),
                        request.getUpdatedAt(),
                        request.getVersion()))
                .toList();
    }

    private List<RequestSkill> skillsOf(HiringRequest request) {
        return catalogDirectory.findSkills(request.getSkillIds()).values().stream()
                .sorted(Comparator.comparing(CatalogSkill::label, POLISH_ORDER))
                .map(skill -> new RequestSkill(skill.id(), skill.label(), skill.verified(), skill.reviewPending()))
                .toList();
    }

    private RequestCity cityOf(long cityId) {
        CatalogCity city = catalogDirectory.findCity(cityId).orElseThrow();
        return new RequestCity(city.id(), city.name(), city.municipality(), city.county(), city.voivodeship());
    }

    private List<RequestFieldOfStudy> fieldsOfStudyOf(HiringRequest request) {
        return request.getFieldOfStudyCodes().stream()
                .sorted()
                .map(code -> catalogDirectory.findFieldOfStudy(code).orElseThrow())
                .map(field -> new RequestFieldOfStudy(field.code(), field.name()))
                .toList();
    }
}
