---
paths:
  - "cm-matching/**"
  - "cm-app/src/test/java/com/candidate_manager/matching/**"
  - "**/db/migration/*matching*"
---

# Matching (`cm-matching`)

- Triggers, through the outbox: `CandidateProfileChangedEvent` (every profile save, `cm.candidate`),
  `HiringRequestPublishedEvent` and `HiringRequestClosedEvent` (`cm.hiring`). Each carries the full state matching
  needs (coordinates included), so `cm-matching` never reads other modules' tables.
- `cm-matching` keeps its own copy (`matching_candidate`, `matching_request` and their skills) and matches with one
  `INSERT ... SELECT` per event: a candidate against open requests, or a request against candidates. Only rows sharing
  at least one skill are considered, then the rules from `CLAUDE.md` (skill share `matched * 100 >= required *
  matching.skill-threshold-percent`, work mode, `distance_km` within the radius unless remote or relocating, minimum
  education and experience as ranks, any listed field of study, complete profile, open and not expired request).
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
  requests are left out. Candidates stay anonymous until both sides agree (next stage).
- No `MatchProposedEvent` yet: it comes with its first consumer (notifications).
