# 3-AA-HARN-CIRISK: `mch java-risk` and `mch ci-triage`

Files: `tools/mcharness/javarisk.py`, `tools/mcharness/citriage.py`, `tools/mcharness/data/citriage/known_flaky.json`, `tools/tests/test_javarisk.py` (19 tests), `tools/tests/test_citriage.py` (18), fixtures under `tools/tests/fixtures/javarisk/` (a `base` tree plus one overlay per case) and `tools/tests/fixtures/citriage/` (9 trimmed real job logs). Nothing committed, no other file edited.

## Results

- Acceptance: java-risk FAILs on the rename fixture with a stale caller in `src/gametest` (`TradeGameTests.java:6`), and `python3 tools/mch.py java-risk` on this branch against origin/main prints OK (0 changed .java files; branch equals origin/main).
- ci-triage `--log` classifies all 9 fixtures correctly (compile x2, JUnit x2, Python data check, GameTest x3, empty log = no log).
- Full suite `python3 -m pytest -q tools/tests`: `4 failed, 231 passed`. The 4 failures are not mine: `test_harness_guard::test_guard_is_wired_...` and `test_harness_swarm::test_skill_*` / `test_env_zero_is_unknown_everywhere` need `.claude/agents/mc-researcher.md`, `.claude/skills/mc-swarm/SKILL.md` and an env/guard setup that does not exist yet (another agent's or the WC's files). My two files: 37 passed.

## java-risk: what it catches and misses

Input: merge base of `--base` (default origin/main) and HEAD against the working tree, plus untracked files, `.java` under `mods-src/` (`--modid X` limits the changed files; callers are searched in all addons' main, test, gametest).
Catches (FAIL, `file:line`): a removed or renamed method, or one that lost or gained parameters, with a caller still using the old form (also constructors, `Type::name` references); removed or renamed classes still imported or used from the old package; removed fields and constants (`Type.NAME`, static imports, bare use in the same file); an own-package import with no source file (also static imports and wildcard packages); `package` not matching the path; unbalanced `{ } ( ) [ ]` with strings, chars, text blocks and comments ignored.
WARN instead of FAIL: same-arity change of parameter types (one line per file); a hit where another class declares the same name or constructor with a compatible arity, or the name is very common (`get`, `add`, ...); argument counts it cannot read (commas inside generics).
Misses (it is text matching, not javac; stated in its output): duplicate variables (CI run 48058755924), `not public` access errors and wrong types at a call (only a WARN for retyped parameters), inherited members, overload resolution, missing imports of JDK or library classes, generated code. A pass does not mean it compiles.
Calibration: bracket check clean on all 1258 `.java` files (4 s). Run against 12 historic bases of already-green code (53 to 289 changed files each) it gave 0 FAIL after two false-positive fixes (nested `Result` records sharing a constructor name; `Record::accessor` method references). Typical run: 0.2 to 5 s.

## ci-triage: output on real failed runs (live `gh api`, REST only; 9 calls)

Classes: javac compile (deduplicated file:line and message), JUnit (test names plus first reason line), GameTest (names from the summary list plus the `LogTestReporter` reason), Python data check (log has a `Run python ...` group and `ERROR`/`Traceback` lines), no log, unclassified (last error lines, never a pass). Offline: `--log FILE...`; `--touched PATH...` supplies changed files. Without it, the changed files come from `compare` of the PR base and the run commit (found through `commits/{sha}/pulls`); if none can be listed the verdict says so.

Compile error, run 48058755924:
```
FAIL Build and test Colony Nations (147451011627) [step Build and unit tests (and compile the in-game tests)]: javac compile error, 1 error(s)
FAIL   colonynations/src/gametest/java/.../LedgerChaptersGameTests.java:306: variable seen is already defined in method ledgerTerritoryEconomyFaithAndImcPages(GameTestHelper)
FAIL fix the root cause: javac compile error. Never skip or disable a test to get green; re-run a failed job at most once.
```
GameTest failure, run 48191904954 (exit 1):
```
FAIL   sackandrazeofarealcolony: citizen 0 of cncr_d_town was not created
FAIL   lootsackandsubjugatetakecaptivesliberatefreesthem: no war with e: busy
FAIL fix the root cause: GameTest sackandrazeofarealcolony, lootsackandsubjugatetakecaptivesliberatefreesthem. ...
```
Known flaky, run 48104871174 (exit 0):
```
WARN   toolsandplanting: wait_crops: nothing planted on the field after 36000 ticks (stage HOED), ... [KNOWN FLAKY: ...]
WARN only known flaky GameTest toolsandplanting failed on a change that does not touch its code: say so in the PR, re-run the failed job once, do not change unrelated code; never skip or disable a test
```
Known flaky on a change that does touch it, run 48444620367 (PR 192's last commit; exit 1):
```
FAIL known flaky GameTest toolsandplanting failed on a change that touches its code: treat it as a real failure, read the reason line
```
`--pr 192` and `--branch B` resolve to the newest failed run and work the same way.

## Flaky-test status (PR 192, merged 2026-12-10 01:08Z)

`known_flaky.json` is seeded with the three tests, their 17/8/6 failure counts, code paths, the CLAUDE.md guidance and the PR 192 status. Finding: PR 192 did not end `toolsandplanting` failures. Its docs say 4 of 4 runs passed on e945238, but run 48444620367 (head dda999d, which contains the fix) failed it: "nothing planted on the field after 3 colony day(s), 71180 ticks (stage HOED)", colony day 3, farmland 81, the farmer WORKING with AI IDLE. So the three-day allowance did not cover that case; the file records it as "fixed by PR 192 but seen again once". The other two tests (`anaifactionfindsandfoundsanoutpostsite`, `eventsandsoak`) have no failure after the merge in the data I could read; only one run exists after 01:08Z in the repo's run list, so that is weak evidence. Worth a look by the owner of PR 192's follow-up (CLAUDE.md and `docs/claude/ci-and-testing.md` still say fixed).

## Notes for the WC

- `/mnt/project-files/kpi/ci-failures/` was read for run and job ids only; logs came from `gh api .../actions/jobs/{id}/logs` and are trimmed (no tokens or personal paths found).
- Memory: nothing new to record.
