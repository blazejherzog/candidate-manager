---
paths:
  - "cm-hiring/**"
  - "cm-app/src/test/java/com/candidate_manager/hiring/**"
  - "**/db/migration/*hiring*"
---

# Hiring requests (`cm-hiring`)

- A recruiter creates a draft with a position name (`POST /api/hiring-requests`, 201 with `Location`), saves the rest
  step by step (`PUT`, every field optional in a draft), publishes it (`POST .../publish`), closes it
  (`POST .../close`) or copies it as a new draft (`POST .../duplicate`). Only a draft can be changed or deleted
  (`DELETE ...?version=`); a published request is frozen, because matches and notifications refer to its content.
- Publishing requires at least one skill, a work mode, a city and a radius unless the work is `REMOTE`, and an employer
  profile with a company name; every missing item is reported in `errors[]` (400). The database repeats the location and
  date rules as `CHECK` constraints for non-draft rows; the skill count spans rows, so only the service checks it.
- A published request is open for 60 days: `open_until` = publication date + 60 (business clock), last day inclusive.
  Expiration is derived, not stored: the API state is `EXPIRED` when the status is `OPEN` and `open_until` is before
  today, so it changes exactly at midnight without a scheduler. Anything acting on open requests (matching) uses the same
  condition. `GET /api/hiring-requests?state=` filters by `DRAFT`, `OPEN`, `EXPIRED` or `CLOSED`.
- Skills: at most 20 after resolution, picked (`skillIds`) or typed (`customSkills`, resolved through
  `CatalogDirectory.resolveCustomSkill` exactly like candidate skills, so matching compares the same ids). A skill
  merge replaces the custom id in every request, published ones included: the meaning stays the same. Radius is
  one of 10, 25, 50, 100, 200 km. Fields of study (any of them is enough) require a minimum education level.
- Owner is the JWT `sub` (`recruiter_user_id`); another recruiter gets 404, a candidate 403.
- Every change, publication, closing and deletion sends the `version` the client saw; another version answers 409, and
  `@Version` resolves overlapping transactions (a publication and a change of the same draft: one wins).
- Publishing and closing publish `HiringRequestPublishedEvent` / `HiringRequestClosedEvent` (`cm.hiring`) in the same
  transaction, with `HiringRequestCriteria`: everything matching needs, including the city's coordinates (none for
  remote work).
- Match preview: `GET /api/hiring-requests/{id}/match-preview` (owner, drafts only; 409 after publication) counts the
  candidates the saved draft would match, as a funnel: skills, then location, then education and experience when the
  draft sets them. Criteria come from the same `criteriaOf` as publication; `MatchPreviewDirectory` (implemented by
  `cm-matching`) counts on the matching copies. Only numbers leave the API, and counts from 1 to 4 are returned as
  `fewerThanFive` without the number, so narrowing the requirements cannot single out a candidate.
