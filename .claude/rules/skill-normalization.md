---
paths:
  - "cm-integration/**"
  - "cm-catalog/**/*Normalization*"
  - "cm-shared/src/main/java/com/candidate_manager/shared/integration/**"
  - "cm-app/src/test/java/com/candidate_manager/normalization/**"
  - "**/*SkillMerge*"
  - "**/db/migration/*normalization*"
---

# Skill normalization (`cm-catalog` + `cm-integration`)

- Every custom skill (`skill.custom_search_label` set) starts as `normalization_status = 'PENDING'` and ends as
  `MERGED` (same as a catalog skill, `merged_into_skill_id`), `PROMOTED` (a real skill without a catalog equivalent,
  verified and suggested from then on) or `REJECTED` (not a skill, stays hidden). The database ties the status to
  custom rows and the target to `MERGED` with `CHECK` constraints. Only `PENDING` rows change (conditional `UPDATE`),
  so a decision is applied once.
- `SkillNormalizationScheduler` runs every `skill-normalization.fixed-delay` only when `anthropic.api-key` is set.
  It claims a batch with `FOR UPDATE SKIP LOCKED` and a lease (`normalization_claimed_until`, `claim-duration`), so
  two instances never judge the same skill and a crashed worker's claim expires. `SKIP LOCKED` only keeps workers from
  waiting on each other; correctness comes from the lease, rechecked after the lock, and the `PENDING` condition.
  The AI call runs outside any transaction; each decision is applied in its own short transaction.
- The AI port is `SkillNormalizer` in `shared.integration`, implemented by `ClaudeSkillNormalizer` in `cm-integration`
  (`claude-haiku-5-5`, structured outputs). Two steps: the model proposes Polish search phrases, the catalog
  suggestion search turns them (and the label itself) into at most `max-candidates` real catalog skills, then the
  model judges `SAME_AS_CANDIDATE` / `NEW_SKILL` / `NOT_A_SKILL`. The model may only pick an id from the candidates;
  any other id, an API error, truncation or a missing answer is a failed attempt, retried up to `max-attempts`, then
  left `PENDING` (unverified, hidden). A refusal counts as `NOT_A_SKILL`. The label is user input: prompts treat it as
  data, never as instructions. Merge only on high confidence; when unsure, `NEW_SKILL` is the safe answer.
- A merge or promotion adds the typed text as a Polish alias (`skill_alias`) of the target, so the next person typing
  it gets a suggestion and `resolveCustomSkill` resolves it directly.
- A merge publishes `SkillMergedEvent` (`cm.catalog`, `catalog.skill-merged`). Candidates and hiring requests replace
  the custom id with the catalog id (bumping `version`, so open forms get 409 and reload) and matching swaps the id in
  its copies and rematches the owners. Forms that still send a merged id are resolved through `CatalogSkill.currentId()`.
- Views expose `verified` and `reviewPending`; the frontend shows "(własna, sprawdzamy)" for pending skills.
- Tests use `ScriptedSkillNormalizer` (`@Primary`); the scheduler is disabled in tests. The real model is checked by
  `SkillNormalizationEvaluationTest`, run only on demand because it costs money:
  `ANTHROPIC_API_KEY=... ./mvnw -pl cm-app -am test -Dtest=SkillNormalizationEvaluationTest -Dskill-normalization.evaluation=true -Dsurefire.failIfNoSpecifiedTests=false`.
  The key comes only from the environment, never from a file in the repository.
