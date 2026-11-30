---
paths:
  - "cm-employer/**"
  - "cm-app/src/test/java/com/candidate_manager/employer/**"
  - "**/db/migration/*employer*"
---

# Employers (`cm-employer`)

- The employer profile is created asynchronously from `RecruiterRegisteredEvent` (queue
  `cm-employer.recruiter-registered`), like the candidate profile: right after registration `GET /api/employers/me`
  answers 404 for a moment and the client retries. Never create it on read or on save.
- One recruiter is one employer in the MVP: company data lives on the recruiter's profile. Several recruiters of one
  company need a separate company entity later.
- `GET`/`PUT /api/employers/me` require the `RECRUITER` role and find the profile by the JWT `sub`. `PUT` replaces all
  editable fields (recruiter name and phone, company name, description, website, city), checks `version` (409) and
  answers 400 with the field name for an unknown city.
- The profile is `complete` once it has a company name; only then may the recruiter publish hiring requests
  (`EmployerDirectory`, checked by `cm-hiring`). Candidates see the company data in notifications; the recruiter's
  name and phone only after both sides agreed.
