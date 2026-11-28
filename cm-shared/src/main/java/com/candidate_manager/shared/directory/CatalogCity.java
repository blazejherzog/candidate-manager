package com.candidate_manager.shared.directory;

public record CatalogCity(long id, String name, String municipality, String county, String voivodeship,
                          double latitude, double longitude) {
}
