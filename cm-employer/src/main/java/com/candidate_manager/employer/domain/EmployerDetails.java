package com.candidate_manager.employer.domain;

public record EmployerDetails(
        String firstName,
        String lastName,
        String phoneNumber,
        String companyName,
        String companyDescription,
        String website,
        Long cityId,
        String nip) {

    @Override
    public String toString() {
        return "EmployerDetails[***]";
    }
}
