# 3-AA-HARN-MODCHK: `mch preflight`

Files: `tools/mcharness/modcheck.py`, `tools/mcharness/data/modcheck/{pins,mixins,reflection}.json`, `tools/tests/test_modcheck.py`, `tools/tests/fixtures/modcheck/good/`.
Usage: `python3 tools/mch.py preflight <modid>|all [--only <check>]... [--json] [--allow-pin-change] [--strict-lang] [--root DIR]`. Exit 1 on any FAIL. Standard library only, no gradle, no network. A check that crashes is reported as a FAIL.

## Checks
- pins (a): `neo_version`, `minecolonies_file`, `blockui_file`, `structurize_file`, `domum_file` in `gradle.properties` equal `pins.json`. `--allow-pin-change` makes a mismatch WARN.
- version (b): `mod_version` is `MAJOR.MINOR.PATCH[-label]`; `mod_id` equals the folder and the `modId` in `neoforge.mods.toml`; the toml declares a `minecolonies` dependency.
- jars (c): no `.jar` tracked by git (`git ls-files`, read only) or in the working tree outside `build/`.
- mixins (d): every `*.mixins.json` and each class it lists (`mixins`, `client`, `server`) must be in `mixins.json`; also any Java file with `@Mixin(` must be listed. Otherwise FAIL "a new Mixin needs Scott's decision".
- reflection (e): `setAccessible(`, `getDeclaredField`, `getDeclaredMethod`, `Class.forName(`, `privateLookupIn`, `ObfuscationReflectionHelper` in `src/main/java` (comment lines skipped), keyed by addon, file and token against `reflection.json`.
- json (f): every `*.json` under `src/main/resources` parses, with duplicate keys rejected through `object_pairs_hook`.
- paths (g): every segment under `assets/` and `data/` matches `[a-z0-9_.-]+`.
- lang (h): literal keys starting with `<modid>.` passed to `translatable(`, `translatableWithFallback(`, `translatableEscape(` must be in `assets/<modid>/lang/en_us.json`. A literal followed by `+` is a prefix and is skipped. Gaps are WARN with the count, FAIL with `--strict-lang`.
- docs (i): `mod_version` appears in a `.md` under `docs/` or in the README, else WARN.

## Result on this tree (`python3 tools/mch.py preflight all`, exit 0)
```
OK   [colonyfreight] mixins: 0 config(s), all allowlisted
OK   [colonyfreight] reflection: 0 allowlisted use(s), no new use
OK   [colonyfreight] lang: 118 literal keys all in en_us.json
WARN [colonyfreight] docs: mod_version 0.6.0-phase6 is not mentioned under docs/ or README.md
OK   [colonyminds] mixins: 0 config(s), all allowlisted
OK   [colonyminds] reflection: 0 allowlisted use(s), no new use
OK   [colonyminds] lang: 18 literal keys all in en_us.json
WARN [colonyminds] docs: mod_version 0.0.2-design is not mentioned under docs/ or README.md
OK   [colonynations] mixins: 3 config(s), all allowlisted
OK   [colonynations] reflection: 1 allowlisted use(s), no new use
OK   [colonynations] lang: 1282 literal keys all in en_us.json
OK   [colonynations] docs: mod_version 0.155.0-overhaul30 mentioned in docs/overhaul/roadmap.md
OK   [colonyrelations] mixins: 0 config(s), all allowlisted
OK   [colonyrelations] reflection: 0 allowlisted use(s), no new use
OK   [colonyrelations] lang: 142 literal keys all in en_us.json
OK   [colonyrelations] docs: mod_version 0.7.0-singleplayer mentioned in docs/single-player-report.md
OK preflight all: 0 FAIL, 2 WARN
```
All other lines are OK for all four addons (pins, version, jars, json, paths).
Survey notes: the lang survey found no gaps on this tree (colonynations 1282 literal keys, all present), so no gap is hidden. The two docs WARNs are real: neither `colonyfreight` 0.6.0-phase6 nor `colonyminds` 0.0.2-design appears in its docs or README. I did not touch addon docs.

## Allowlist entries
Mixins (`mixins.json`, all colonynations; CLAUDE.md names the decisions):
- `colonynations.worldmap.mixins.json` -> `mixin.worldmap.WorldMapHighlighterRegistryMixin`: D-T1, Xaero World Map `HighlighterRegistry.end()`.
- `colonynations.minimap.mixins.json` -> `mixin.minimap.MinimapHighlighterRegistryMixin`: D-T1, Xaero Minimap.
- `colonynations.citizen.mixins.json` -> `mixin.citizen.CitizenAIServiceMixin`: D-R1, MineColonies citizen AI (citizens walk to the temple).

Reflection (`reflection.json`): the whole tree has exactly one use.
- colonynations `core/ServiceKeeper.java` `Class.forName(`: `hookActive()` looks up MineColonies' `CitizenAI` by name only to ask whether the D-R1 Mixin's `Hooked` interface applied; it reads no private member and returns false on `ClassNotFoundException` or `LinkageError`. (Read from the code, lines about 105-120.)

Pins: neo_version 21.1.238, minecolonies_file 9624268, blockui_file 7541336, structurize_file 9680037, domum_file 7789217. `colonynations` also carries xaero_*_file properties; they are not pinned by this check.

## Tests
`python3 -m pytest -q tools/tests/test_modcheck.py`: 22 passed in 0.13s. Each check has a failing-fixture test (the good fixture is copied to a tmp dir and broken per test); the real colonynations Mixins are also asserted OK.
Full suite `python3 -m pytest -q tools/tests`: 187 passed, 4 failed, all in other agents' files and not mine: `test_harness_guard.py::test_guard_is_wired_project_wide_and_not_in_agent_frontmatter` and `test_harness_swarm.py` (`test_env_zero_is_unknown_everywhere`, `test_skill_example_plan_passes_plan_check`, `test_skill_and_agents_name_only_real_commands_and_flags`). Causes seen: `.claude/agents/mc-researcher.md` and `.claude/skills/mc-swarm/SKILL.md` do not exist yet, and one output-text assertion. Not touched.

## Limits
Regex scan, not a Java parser: a translation key built across lines other than the first string argument, or a reflection token inside a string literal, is judged as text. The jar check relies on `git ls-files` and silently falls back to the tree walk when git is unavailable.
