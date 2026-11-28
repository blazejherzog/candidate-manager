# Catalog sources

## Skills: ESCO
- Files: `esco/skills_pl.csv.gz`, `esco/skills_en.csv.gz` (`skills_pl.csv` and `skills_en.csv` of the CSV package,
  gzipped without changes).
- Source: ESCO dataset v1.2.1, https://esco.ec.europa.eu/en/use-esco/download (CSV, Polish and English).
- License: European Commission, free reuse with acknowledgement of the source (Commission Decision 2011/833/EU).
  "This service uses the ESCO classification of the European Commission."

## Cities: GeoNames
- Files: `geonames/PL.txt.gz` (`PL.txt` from https://download.geonames.org/export/dump/PL.zip, unchanged),
  `geonames/admin2Codes-PL.txt.gz` (lines starting with `PL.` from
  https://download.geonames.org/export/dump/admin2Codes.txt).
- Downloaded 2026-11-28.
- License: Creative Commons Attribution 4.0, GeoNames (https://www.geonames.org).

## Fields of study: ISCED-F 2013
- Migration `V3__insert_fields_of_study.sql`, Polish labels of the ISCED-F 2013 concept scheme from the ESCO API
  (https://ec.europa.eu/esco/api, scheme `http://data.europa.eu/esco/concept-scheme/isced-f`), downloaded 2026-11-28,
  first letter capitalized and "ICT" in upper case.
- Classification: UNESCO Institute for Statistics, ISCED Fields of Education and Training 2013.

## Refreshing a source
Add the new files under a new name and a new migration that upserts the rows by their stable ids (profiles refer to
them); never change a file an applied migration reads, because its checksum is validated.
