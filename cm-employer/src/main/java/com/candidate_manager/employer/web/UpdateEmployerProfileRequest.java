package com.candidate_manager.employer.web;

import com.candidate_manager.employer.domain.EmployerDetails;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

record UpdateEmployerProfileRequest(
        @NotBlank @Size(max = 255) String firstName,
        @NotBlank @Size(max = 255) String lastName,
        @Pattern(regexp = E164_PHONE_NUMBER, message = "must be in E.164 format, e.g. +48123456789") String phoneNumber,
        @Size(max = 200) String companyName,
        @Size(max = 500) String companyDescription,
        @Size(max = 255) @Pattern(regexp = WEBSITE, message = "must start with http:// or https://") String website,
        Long cityId,
        @Pattern(regexp = NIP, message = "must have 10 digits") String nip,
        @NotNull Long version) {

    static final String E164_PHONE_NUMBER = "\\+[1-9][0-9]{7,14}";
    static final String WEBSITE = "https?://\\S+\\.\\S+";
    static final String NIP = "[0-9]{10}";

    UpdateEmployerProfileRequest {
        firstName = strippedOrNullIfBlank(firstName);
        lastName = strippedOrNullIfBlank(lastName);
        phoneNumber = strippedOrNullIfBlank(phoneNumber);
        companyName = strippedOrNullIfBlank(companyName);
        companyDescription = strippedOrNullIfBlank(companyDescription);
        website = strippedOrNullIfBlank(website);
        nip = nip == null ? null : strippedOrNullIfBlank(nip.replaceAll("[\\s-]", ""));
    }

    EmployerDetails toDetails() {
        return new EmployerDetails(firstName, lastName, phoneNumber, companyName, companyDescription, website, cityId, nip);
    }

    private static String strippedOrNullIfBlank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @Override
    public String toString() {
        return "UpdateEmployerProfileRequest[version=%d]".formatted(version);
    }
}
