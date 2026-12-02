package com.candidate_manager.employer;

import com.candidate_manager.shared.integration.CompanyRegistry;
import com.candidate_manager.shared.integration.CompanyRegistryLookup;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ScriptedCompanyRegistry implements CompanyRegistry {

    private final Map<String, CompanyRegistryLookup> lookups = new ConcurrentHashMap<>();

    public void script(String nip, CompanyRegistryLookup lookup) {
        lookups.put(nip, lookup);
    }

    @Override
    public CompanyRegistryLookup lookup(String nip) {
        return lookups.getOrDefault(nip, CompanyRegistryLookup.found("FIRMA TESTOWA SP. Z O.O.", "Czynny", "UL. TESTOWA 1, 00-001 WARSZAWA"));
    }
}
