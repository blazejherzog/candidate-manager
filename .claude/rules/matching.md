---
paths:
  - "cm-matching/**"
  - "cm-app/src/test/java/com/candidate_manager/matching/**"
  - "**/db/migration/*matching*"
---

# Matching (`cm-matching`)

- Triggers, through the outbox: `CandidateProfileChangedEvent` (every profile save, `cm.candidate`),
  `HiringRequestPublishedEvent` and `HiringRequestClosedEvent` (`cm.hiring`), `SkillMergedEvent` (`cm.catalog`: swap
  the custom id for the catalog id in both copies, recompute `required_skill_count`, rematch every owner). Each carries the full state matching
  needs (coordinates included), so `cm-matching` never reads other modules' tables.
- `cm-matching` keeps its own copy (`matching_candidate`, `matching_request` and their skills) and matches with one
  `INSERT ... SELECT` per event: a candidate against open requests, or a request against candidates. Only rows sharing
  at least one skill are considered, then the rules from `CLAUDE.md` (skill share `matched * 100 >= required *
  matching.skill-threshold-percent`, work mode, `distance_km` within the radius unless remote or relocating, minimum
  education and experience as ranks, any listed field of study, complete profile, open and not expired request).
- The rules live once in `MatchingRules` (SQL fragments over `request` and `candidate`); matching and the draft match
  preview (`MatchPreviewRepository`, a read-only count over a parameter row named `request`) both use them, so the
  preview cannot drift from matching. The preview takes no matching lock: it is an estimate.
- Ranks are enum ordinals (`MatchingRanks`): keep `EducationLevel` and `ExperienceRange` ordered from lowest to
  highest; reordering them changes matching.
- Event order: a candidate copy is replaced only by a higher `profile_version` (`ON CONFLICT ... WHERE`), so an outdated
  or redelivered event changes nothing. A closed event may arrive before the published one: it inserts the request
  as closed, and the published event then finds the row and does nothing.
- Every matching transaction first takes the PostgreSQL advisory lock `MatchingLock` (`pg_advisory_xact_lock`).
  Without it a candidate saving the profile while a fitting request is published would be missed: under read
  committed neither transaction sees the other's uncommitted copy. Matching statements take milliseconds, so the
  serialization is cheap; measure before replacing it.
- `candidate_match` has `UNIQUE (hiring_request_id, candidate_id)` with `ON CONFLICT DO NOTHING`: one match per pair,
  however often both sides change. A match stays when the candidate later stops fitting; only new matches follow the
  current data.
- `GET /api/matching/hiring-requests/summary?hiringRequestIds=` (`RECRUITER`, at most 100 ids) returns match counts
  of the caller's published requests, owned by `matching_request.recruiter_user_id`; drafts and other recruiters'
  requests are left out.
- Every new match publishes `MatchProposedEvent` (`cm.matching`) in the same transaction; the matching statement returns
  the new rows (`WITH inserted AS (INSERT ... RETURNING ...)`). Copies saved before the candidate's `user_id` was
  carried by events cannot be notified and are logged.
- Lifecycle (double opt-in, `Match`): `PROPOSED` -> `CANDIDATE_INTERESTED` | `CANDIDATE_DECLINED`;
  `CANDIDATE_INTERESTED` -> `RECRUITER_CONFIRMED` | `RECRUITER_DECLINED`. Every answer is final and sends the
  `version` the client saw (409 otherwise; `@Version` for overlapping answers). A `PROPOSED` match of a closed or
  expired request is shown as `EXPIRED` (derived, not stored) and cannot be answered; a candidate who was already
  interested can still be confirmed or declined after closing.
- Privacy, enforced by the API: the recruiter sees an anonymous entry (state and skill counts) until the candidate is
  interested, then the candidate's contact (`CandidateDirectory`), city, skills, education and experience. The candidate
  sees the company (live from `EmployerDirectory`) from the start and the recruiter's name, email and phone only after
  `RECRUITER_CONFIRMED`.
- API: candidate `GET /api/candidate/matches[/{id}]`, `POST .../{id}/interest|decline`; recruiter
  `GET /api/hiring-requests/{id}/matches`, `GET /api/recruiter/matches/{id}`, `POST .../{id}/confirm|decline`. Another
  user's match answers 404. Interest publishes `CandidateInterestedEvent`, the recruiter's answer
  `RecruiterRespondedEvent`; a candidate's decline notifies nobody.
- `MatchDirectory.findConfirmedMatch` (`shared.directory`) gives `cm-meeting` the participants of a `RECRUITER_CONFIRMED`
  match; other states are not found.
