---
paths:
  - "**/db/migration/**"
  - "**/domain/**/*.java"
  - "**/infrastructure/**/*.java"
---

# Database and migrations

- Schema is managed exclusively by Flyway. Hibernate only validates it: `spring.jpa.hibernate.ddl-auto: validate`.
- All migrations live in `cm-app/src/main/resources/db/migration` (one ordered history for the whole monolith).
- **Never modify an applied migration.** Every schema change = a new `V<n>__<description>.sql` file.
- Integrity constraints (UNIQUE, FK, CHECK) are defined in the database, not only in code.
- A constraint on a new column is added only after the existing rows are filled in (add column, `UPDATE`, then
  `ADD CONSTRAINT`): PostgreSQL checks it against existing rows at once. Tests start from an empty database, so they
  miss this; check a migration that backfills data against a database with existing rows.
- The one exception so far: V11 was reordered this way before it was applied to any persistent database (2026-12-04).
