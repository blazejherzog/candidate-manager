package com.candidate_manager.matching.infrastructure;

final class MatchingRules {

    static final String OPEN_REQUEST = "NOT request.closed AND request.open_until >= :today";
    static final String COMPLETE_PROFILE = "candidate.complete";
    static final String SKILL_SHARE = "shared.matched_skill_count * 100 >= request.required_skill_count * :thresholdPercent";
    static final String LOCATION = """
            (request.work_mode = ANY (candidate.work_modes)
             AND (request.work_mode = 'REMOTE'
                  OR candidate.willing_to_relocate
                  OR distance_km(request.latitude, request.longitude, candidate.latitude, candidate.longitude) <= request.radius_km))""";
    static final String EDUCATION = """
            ((request.min_education_rank IS NULL OR candidate.education_rank >= request.min_education_rank)
             AND (cardinality(request.field_of_study_codes) = 0 OR candidate.field_of_study_code = ANY (request.field_of_study_codes)))""";
    static final String EXPERIENCE = "(request.min_experience_rank IS NULL OR candidate.experience_rank >= request.min_experience_rank)";
    static final String ELIGIBILITY = String.join("\nAND ", OPEN_REQUEST, COMPLETE_PROFILE, LOCATION, EDUCATION, EXPERIENCE, SKILL_SHARE);

    private MatchingRules() {
    }
}
