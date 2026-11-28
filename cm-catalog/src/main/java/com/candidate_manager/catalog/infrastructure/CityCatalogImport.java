package com.candidate_manager.catalog.infrastructure;

import com.candidate_manager.catalog.domain.SearchText;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Component
public class CityCatalogImport implements JavaMigration {

    private static final String PLACES_SOURCE = "catalog/geonames/PL.txt.gz";
    private static final String COUNTIES_SOURCE = "catalog/geonames/admin2Codes-PL.txt.gz";
    private static final String FIELD_SEPARATOR = "\t";
    private static final String POPULATED_PLACE_CLASS = "P";
    private static final String MUNICIPALITY_CODE = "ADM3";
    private static final String UNKNOWN_VOIVODESHIP_CODE = "00";
    private static final Set<String> POPULATED_PLACE_CODES = Set.of("PPL", "PPLA", "PPLA2", "PPLA3", "PPLA4", "PPLC");
    private static final Pattern COUNTY_PREFIX = Pattern.compile("^powiat\\s+", Pattern.CASE_INSENSITIVE);
    private static final Pattern MUNICIPALITY_PREFIX = Pattern.compile("^gmina\\s+", Pattern.CASE_INSENSITIVE);
    private static final Map<Long, String> POLISH_NAMES_OF_ENGLISH_EXONYMS = Map.of(756135L, "Warszawa");
    private static final Map<String, String> VOIVODESHIPS = Map.ofEntries(
            Map.entry("72", "dolnośląskie"),
            Map.entry("73", "kujawsko-pomorskie"),
            Map.entry("74", "łódzkie"),
            Map.entry("75", "lubelskie"),
            Map.entry("76", "lubuskie"),
            Map.entry("77", "małopolskie"),
            Map.entry("78", "mazowieckie"),
            Map.entry("79", "opolskie"),
            Map.entry("80", "podkarpackie"),
            Map.entry("81", "podlaskie"),
            Map.entry("82", "pomorskie"),
            Map.entry("83", "śląskie"),
            Map.entry("84", "świętokrzyskie"),
            Map.entry("85", "warmińsko-mazurskie"),
            Map.entry("86", "wielkopolskie"),
            Map.entry("87", "zachodniopomorskie"));

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("4");
    }

    @Override
    public String getDescription() {
        return "import cities";
    }

    @Override
    public Integer getChecksum() {
        return CatalogResource.checksumOf(PLACES_SOURCE, COUNTIES_SOURCE);
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context context) throws Exception {
        Map<String, String> counties = readCounties();
        Map<String, String> municipalities = new HashMap<>();
        List<GeoNamesRecord> places = new ArrayList<>();
        try (BufferedReader reader = CatalogResource.openGzipped(PLACES_SOURCE)) {
            reader.lines().map(GeoNamesRecord::parse).forEach(record -> {
                if (MUNICIPALITY_CODE.equals(record.featureCode())) {
                    municipalities.put(record.municipalityKey(), MUNICIPALITY_PREFIX.matcher(record.name()).replaceFirst(""));
                } else if (record.isPopulatedPlaceInKnownVoivodeship()) {
                    places.add(record);
                }
            });
        }
        CopyRows cities = new CopyRows("city",
                "id", "name", "municipality", "county", "voivodeship", "latitude", "longitude", "population", "search_name");
        places.forEach(place -> cities.add(
                place.id(),
                polishNameOf(place),
                place.hasMunicipality() ? municipalities.get(place.municipalityKey()) : null,
                counties.get(place.countyKey()),
                voivodeshipOf(place),
                place.latitude(),
                place.longitude(),
                place.population(),
                SearchText.normalize(polishNameOf(place))));
        cities.copyInto(context.getConnection());
    }

    private static Map<String, String> readCounties() throws IOException {
        Map<String, String> counties = new HashMap<>();
        try (BufferedReader reader = CatalogResource.openGzipped(COUNTIES_SOURCE)) {
            reader.lines().map(line -> line.split(FIELD_SEPARATOR)).forEach(fields ->
                    counties.put(fields[0].substring(fields[0].indexOf('.') + 1), COUNTY_PREFIX.matcher(fields[1]).replaceFirst("")));
        }
        return counties;
    }

    private static String polishNameOf(GeoNamesRecord place) {
        return POLISH_NAMES_OF_ENGLISH_EXONYMS.getOrDefault(place.id(), place.name());
    }

    private static String voivodeshipOf(GeoNamesRecord place) {
        String voivodeship = VOIVODESHIPS.get(place.voivodeshipCode());
        if (voivodeship == null) {
            throw new IllegalStateException("Unknown voivodeship code " + place.voivodeshipCode() + " of place " + place.id());
        }
        return voivodeship;
    }

    private record GeoNamesRecord(long id, String name, String latitude, String longitude, String featureClass,
                                  String featureCode, String voivodeshipCode, String countyCode,
                                  String municipalityCode, long population) {

        static GeoNamesRecord parse(String line) {
            String[] fields = line.split(FIELD_SEPARATOR, -1);
            return new GeoNamesRecord(Long.parseLong(fields[0]), fields[1], fields[4], fields[5], fields[6], fields[7],
                    fields[10], fields[11], fields[12], fields[14].isEmpty() ? 0 : Long.parseLong(fields[14]));
        }

        boolean isPopulatedPlaceInKnownVoivodeship() {
            return POPULATED_PLACE_CLASS.equals(featureClass)
                    && POPULATED_PLACE_CODES.contains(featureCode)
                    && !UNKNOWN_VOIVODESHIP_CODE.equals(voivodeshipCode);
        }

        boolean hasMunicipality() {
            return !municipalityCode.isEmpty();
        }

        String countyKey() {
            return voivodeshipCode + "." + countyCode;
        }

        String municipalityKey() {
            return countyKey() + "." + municipalityCode;
        }
    }
}
