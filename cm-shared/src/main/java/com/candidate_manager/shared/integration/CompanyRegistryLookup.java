package com.candidate_manager.shared.integration;

public record CompanyRegistryLookup(RegistryResult result, String name, String vatStatus, String address) {

    public static CompanyRegistryLookup found(String name, String vatStatus, String address) {
        return new CompanyRegistryLookup(RegistryResult.FOUND, name, vatStatus, address);
    }

    public static CompanyRegistryLookup notFound() {
        return new CompanyRegistryLookup(RegistryResult.NOT_FOUND, null, null, null);
    }

    public static CompanyRegistryLookup unavailable() {
        return new CompanyRegistryLookup(RegistryResult.UNAVAILABLE, null, null, null);
    }
}
