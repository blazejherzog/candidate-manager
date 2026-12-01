---
paths:
  - "cm-candidate/**"
  - "cm-app/src/test/java/com/candidate_manager/candidate/**"
  - "**/db/migration/*candidate*"
---

# Candidates (`cm-candidate`)

- The profile is created asynchronously from `CandidateRegisteredEvent`, so right after registration
  `GET /api/candidates/me` answers 404 for a moment and the client retries. Never create the profile on read:
  it would race with the event consumer.
- `GET` and `PUT /api/candidates/me` require the `CANDIDATE` role. The profile is found by the JWT `sub`
  (`candidate.user_id`), never by a request field. Recruiters have no access to it.
- The profile is the source of truth for the first and last name. Keycloak and its tokens keep the values from
  registration, so clients read names from the profile. `email` is read-only.
- `PUT` replaces all editable fields: text is stripped, a blank or missing optional field is cleared.
  `phoneNumber` is E.164 (`+48123456789`), checked by the request and by the database.
- Profile: `cityId` (catalog city), `willingToRelocate`, `workModes`, skills, optional education (highest level and
  field of study, which requires the level) and `experience` range. It is `complete` with a city, a work mode and a
  skill; only complete profiles take part in matching. The frontend saves after every wizard step, so every field is
  optional in the request.
- Catalog references are foreign keys in the database, but `cm-candidate` reaches the catalog only through
  `CatalogDirectory`: unknown ids answer 400 with the field name, the foreign key is the safety net.
- Skills: `skillIds` picked from suggestions (at most 50) and `customSkills` typed by hand (at most 10, 100
  characters, with a letter or digit). `CatalogDirectory.resolveCustomSkill` maps a custom entry to a catalog skill
  whose label matches it exactly after normalization, otherwise to a shared unverified skill keyed by
  `skill.custom_search_label`, created with `INSERT ... ON CONFLICT DO NOTHING` and read back, so concurrent
  candidates typing the same new skill share one row. Unverified skills are never suggested; AI normalization later
  merges, promotes or rejects them (`skill-normalization.md`), and a merge replaces the id in profiles. At most 50 skills after
  resolution; the limit spans rows, so the request and the service enforce it, not the database.
- Every profile save publishes `CandidateProfileChangedEvent` (`cm.candidate`) in the same transaction, with the
  saved `version` and the city's coordinates, so matching can ignore outdated events.
- Lost updates: the client sends back the `version` it read; another version answers 409. The explicit comparison
  detects saves from an outdated form, `@Version` detects overlapping transactions; both are needed.
  The update is flushed before mapping, so the response carries the new version.
- Personal data stays out of logs and `toString()`; log profile and user ids only.
