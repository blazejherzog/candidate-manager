# Workflow

- Plan first, then implement. Before creating or changing files, present the proposal
  and wait for approval.
- Make changes locally only and show `git diff` afterwards. **Do not commit or push** —
  the developer commits and pushes personally.
- Do not modify files unrelated to the task.
- Do not add dependencies or infrastructure without justification.
- Never claim tests pass unless they were actually run. Report the real result.
- Delegation: after the plan is approved, the `implementer` agent (`.claude/agents`) writes the code and its tests.
  Then the `verifier` (full suites and mutation tests on a scratchpad copy) and the `reviewer` (security, rules, code
  smells, read-only) run in parallel. Their findings go back to the `implementer`. The main session plans,
  coordinates and reports the diff and the real results.
- Commit message format (for reference): `[CM-<n>] Description`.
- Rules that must always apply live in `CLAUDE.md` or in a rule file here without `paths`; rules for one area
  live in a rule file scoped with `paths`. Skills are only for on-demand procedures.
