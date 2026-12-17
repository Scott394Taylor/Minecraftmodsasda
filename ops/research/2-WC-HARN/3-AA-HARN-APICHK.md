# 3-AA-HARN-APICHK: `mch api-check` and `mch api-cite`

## Result
`python3 tools/mch.py api-check all` ran against a real clone of tag `v1.21.1-1.1.1420` (commit eb1f788, `git clone --depth 1` into `.mc-cache/minecolonies-v1.21.1-1.1.1420`; `git ls-remote` confirmed the commit). Exit 0.

| addon | java files | imports checked | resolved | FAIL | WARN |
|---|---|---|---|---|---|
| colonyfreight | 140 | 210 | 210 | 0 | 0 |
| colonyminds | 80 | 94 | 94 | 0 | 0 |
| colonynations | 923 | 583 | 583 | 0 | 0 |
| colonyrelations | 115 | 161 | 161 | 0 | 0 |

- No FAIL on `main` code: nothing to report to the WC as a finding.
- `WARN UNCHECKED 211 com.ldtteam imports` (Structurize, BlockUI, Domum Ornamentum): needs `--source ldtteam=DIR`.
- `colonytrade` is not in `mods-src/` on this checkout (PR #8 is unmerged), so `api-check colonytrade` FAILs with "no folder".
- `api-cite com.minecolonies.api.colony.IColony getName` prints `OK src/main/java/com/minecolonies/api/colony/IColony.java:63` (line verified).

## How resolution works
- Sources: `--source minecolonies=DIR`, else `<root>/.mc-cache/minecolonies-v1.21.1-1.1.1420` if present, else `--fetch` clones it (repo and tag read from `tools/mcharness/data/apicheck/pins.json`); with none of these: FAIL printing the clone command.
- Class import: longest prefix that is a `.java` file, then every remaining segment must be declared (`class|interface|enum|record`) in it. Comments and string literals are blanked first. Static imports resolve their class part the same way (a missing class FAILs, a missing member WARNs). Wildcards check the package or class.
- Members (heuristic): `Type.member` and `variable.member(` where the variable is declared exactly once in the file with an imported MineColonies type. WARN if the member is not a word in that type's file or its extends/implements files (followed to depth 4, more than the one level asked, because depth 1 gave 324 false WARNs on the real tree). Skipped as unknowable: a variable also declared with another type, used as a lambda parameter or as an `instanceof` pattern variable; a type with a supertype outside the checked tree (vanilla, NeoForge).

## What it cannot check
Overloads, parameter types and return types; members reached through a chain (`a.b().c()`), `var`-typed or inferred variables, fields of other scopes with the same name; vanilla and NeoForge supertypes (member checks silently skipped for those, so a clean 0 WARN is weaker than it looks); `com.ldtteam` names without a source dir; fully qualified names used inline without an import; MineColonies resources (lang keys, blueprints).

## Files
- `tools/mcharness/apicheck.py`, `tools/mcharness/data/apicheck/pins.json`
- `tools/tests/test_apicheck.py` (7 tests: nested class, static import, missing class, missing member WARN, no-checkout FAIL, cite, pins), `tools/tests/fixtures/apicheck/` (fake tree)
- For the WC: add `.mc-cache/` to `.gitignore` (the clone exists at `.mc-cache/minecolonies-v1.21.1-1.1.1420`, ~2066 java files). I did not edit `.gitignore`.

## Tests
- `python3 -m pytest -q tools/tests/test_apicheck.py`: `7 passed in 0.11s`
- `python3 -m pytest -q tools/tests`: `4 failed, 212 passed`. The 4 failures are not mine: `test_harness_guard.py::test_guard_is_wired_project_wide_and_not_in_agent_frontmatter` and `test_harness_swarm.py::{test_env_zero_is_unknown_everywhere, test_skill_example_plan_passes_plan_check, test_skill_and_agents_name_only_real_commands_and_flags}` (missing `.claude/agents/mc-researcher.md` and `.claude/skills/mc-swarm/SKILL.md`, which other agents are creating, plus an env-text assertion).
