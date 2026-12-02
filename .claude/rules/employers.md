---
paths:
  - "cm-employer/**"
  - "cm-app/src/test/java/com/candidate_manager/employer/**"
  - "**/db/migration/*employer*"
  - "cm-integration/src/main/java/com/candidate_manager/integration/registry/**"
  - "cm-app/src/test/java/com/candidate_manager/integration/registry/**"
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
- The profile is `complete` once it has a company name. Candidates see the company data in notifications; the
  recruiter's name and phone only after both sides agreed.
- Verification protects candidates from fake employers: only a `VERIFIED` employer may publish hiring requests
  (`EmployerCard.canPublishHiringRequests`, checked by `cm-hiring`, which reports `employerVerification` in `errors[]`).
  Drafts, the profile and the calendar work without it.
- States: `UNVERIFIED` -> `PENDING` (`POST /api/employers/me/verification`, needs a saved company name and NIP and a
  confirmed e-mail address from `UserAccountDirectory`) ->
  `VERIFIED` | `REJECTED` (with a reason; the recruiter may correct the data and ask again). The NIP is checked with its
  check digit (`Nip`) in the API; the database keeps the format and the state rules as `CHECK` constraints.
- On request the NIP is looked up once in the Ministry of Finance VAT register (`CompanyRegistry` port,
  `WhiteListCompanyRegistry` in `cm-integration`, `GET /api/search/nip/{nip}?date=`, no key) and the result is stored
  with the request (`FOUND`, `NOT_FOUND` for a missing subject or a rejected NIP, `UNAVAILABLE` on any other failure).
  The register lists VAT payers only, so `NOT_FOUND` is a hint for the administrator, never an automatic rejection.
  The lookup runs outside any transaction; the request is stored only if the NIP did not change meanwhile (409).
- Administrators (`ADMIN` realm role, never granted by registration) decide in `/api/admin/employers`: a queue by
  state, details with the register data, whether the e-mail domain matches the website, and other accounts with the
  same NIP (NIP is not unique: several recruiters of one company are allowed). Decisions send the `version` the
  administrator saw (409 otherwise; `@Version` for two administrators at once) and publish
  `EmployerVerificationDecidedEvent` (`cm.employer`) for the recruiter's notification.
- Changing the company name or NIP of a `PENDING` or `VERIFIED` employer returns it to `UNVERIFIED`, so it cannot
  publish until verified again, while candidates keep seeing the approved name (`verified_company_name`,
  `EmployerCard.companyName`); otherwise a verified recruiter could rename the company to impersonate another one.
