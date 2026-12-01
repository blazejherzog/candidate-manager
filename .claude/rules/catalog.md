---
paths:
  - "cm-catalog/**"
  - "cm-app/src/test/java/com/candidate_manager/catalog/**"
  - "**/db/migration/*catalog*"
  - "**/db/migration/*fields_of_study*"
---

# Catalogs (`cm-catalog`)

- Sources live gzipped in `cm-catalog/src/main/resources/catalog` with `SOURCES.md` (origin, version, license,
  how to refresh). Skills: ESCO CSV (Polish and English); cities: GeoNames `PL` dump with Polish counties
  (`admin2Codes`, Polish lines only) and municipalities (`ADM3` records of the same dump); fields of study: ISCED-F 2013
  with Polish labels taken from the ESCO API, stored as SQL inserts.
- Skills and cities are imported by Flyway Java migrations (`SkillCatalogImport`, `CityCatalogImport`): Spring beans
  implementing `JavaMigration`, with the version in code and a checksum of their source files, so a changed source
  fails validation like an edited SQL migration. Refreshing a source means a new migration, never a changed file.
  Rows are loaded with `COPY`.
- Cities are populated places only (`PPL`, `PPLA`-`PPLA4`, `PPLC`), villages included; `city.id` is the GeoNames id.
  Voivodeship names are Polish constants in `CityCatalogImport` (GeoNames has them in English only); places with
  code `00` (no voivodeship, a few bad records) are skipped, any other unknown code fails the import.
  GeoNames names are Polish except English exonyms; the only one among populated places (Warsaw) is replaced in
  `POLISH_NAMES_OF_ENGLISH_EXONYMS`. Polish alternate names of GeoNames are not used: they mix historical and
  municipality names. Same-named places are told apart by municipality and county.
- Skill ids are name-based UUIDs of the ESCO URI, so they are the same in every environment. Only `released`
  concepts are imported. Polish preferred label wins; every Polish and English label becomes an alias.
- Search text (`SearchText`): lower case, diacritics removed (`ł` replaced by hand, it does not decompose),
  punctuation except `+`, `#`, `.` turned into spaces. Imports and queries normalize the same way in Java; the database
  has no `unaccent` (not `IMMUTABLE`, so not indexable).
- Suggestions (`GET /api/catalog/skills`, `/cities`) need a token of any role. Ranking: exact match, then the start of
  the label, then the start of any word, then anywhere; then shorter skill label or larger population. A skill appears
  once, with the best matching alias (`matchedAlias` when it differs from the label).
- Performance guards: trigram GIN indexes for fragments of 3+ characters; shorter keywords match only the start of the
  label, through a range condition on a `COLLATE "C"` index (a `LIKE` prefix with a bound parameter cannot use a
  btree index under a generic plan); keyword at most 100 characters, at most 20 suggestions, 3 s transaction
  timeout answering 503.
- Custom skills typed by users are normalized asynchronously by AI (`skill-normalization.md`); promoted ones are
  suggested like ESCO skills, merged ones resolve to their catalog skill.
- `GET /api/catalog/fields-of-study` returns detailed ISCED-F fields grouped by broad field, without the
  generic, unknown and "not further defined" codes.
