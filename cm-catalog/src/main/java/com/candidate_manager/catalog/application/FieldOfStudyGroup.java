package com.candidate_manager.catalog.application;

import java.util.List;

public record FieldOfStudyGroup(String code, String name, List<FieldOfStudy> fields) {
}
