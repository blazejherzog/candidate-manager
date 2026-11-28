package com.candidate_manager.shared.directory;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface CatalogDirectory {

    Map<UUID, CatalogSkill> findSkills(Collection<UUID> skillIds);

    CatalogSkill resolveCustomSkill(String label);

    Optional<CatalogCity> findCity(long cityId);

    Optional<CatalogFieldOfStudy> findFieldOfStudy(String code);
}
