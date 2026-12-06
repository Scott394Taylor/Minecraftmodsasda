# CI, tests and builds

## Workflows

| Workflow | Addon | Jobs | Artifact |
|---|---|---|---|
| `colonyminds.yml` | Colony Minds | data validation (`tools/validate_data.py`, needs `jsonschema`), `gradle build` + JUnit | `colonyminds-jar` |
| `colonyrelations.yml` | Colony Relations | data validation, `gradle build` + JUnit, then "In-game tests" | `colonyrelations-jar`, `colonyrelations-gametest-logs` |
| `colonynations.yml` | Colony Nations | data validation, `gradle build` + JUnit, then "In-game tests" | `colonynations-jar`, `colonynations-gametest-logs` |
| `colonyfreight.yml` | Colony Freight | `tools/check_data.py`, blueprint check, `gradle build compileGametestJava`, then "In-game tests" | `colonyfreight-jar`, `colonyfreight-gametest-logs` |
| `colonyfreight-bench.yml` | Colony Freight | vanilla vs dispatch benchmark (see below) | `colonyfreight-bench-*` |
| `colonytrade.yml` (PR #8 only) | Colony Trade | `gradle build` | `colonytrade-jar` |
| `checks.yml` (PR #6 only) | whole repo | JSON/TOML parse, forbidden files (JARs, logs, saves, secrets) | none |

Each addon workflow runs on pull requests that touch `mods-src/<modid>/**` or the workflow file, on pushes to
`main` that touch the addon, and by hand (`workflow_dispatch`). All jobs use Ubuntu, Temurin JDK 21 and Gradle
8.14.3 through `gradle/actions/setup-gradle`. A PR that changes only `docs/`, `CLAUDE.md` or `.claude/` runs no
workflow at all.

## Running CI from a local session (step by step)

Long runs go to GitHub Actions (Scott's choice, 2026-12-05), so this is the normal way to build and test.

1. Commit on a branch and push it: `git push -u origin <branch>`.
2. Open a PR to `main` that touches the addon's folder; the addon's workflow starts on its own. To run it on a branch
   without a PR (or again), dispatch it: `gh workflow run colonynations.yml --ref <branch>`.
3. Find the run: `gh run list --workflow colonynations.yml --branch <branch> --limit 3`.
4. Wait for it without polling by hand: `gh run watch <run-id> --exit-status` (a build is a few minutes; the
   in-game tests take a few more; the job limit is 60 minutes).
5. Read the result:
   - `gh run view <run-id>` shows each job; `gh run view <run-id> --log-failed` prints the failing steps' logs.
   - JUnit failures: download `<modid>-test-report` (uploaded only on failure) and open
     `build/reports/tests/test/index.html`.
   - In-game tests: see "Reading GameTest results" below.
6. Get the jar: `gh run download <run-id> -n <modid>-jar -D <folder>`. Installing it on the PC follows
   `pc-instance.md`.

Fix a red run at its root cause. Never skip, disable or loosen a test (for example by raising its tick limit) to get
green, and re-run a failed job at most once to check whether a failure repeats:
`gh run rerun <run-id> --failed`.

## GameTests

- Code lives in `mods-src/<modid>/src/gametest/` (its own Gradle source set, never shipped in the jar). Tests are
  classes with `@GameTestHolder(<MOD_ID>)` and `@PrefixGameTestTemplate(false)`; each test is a public method with
  `@GameTest(template = "empty", timeoutTicks = ..., batch = "...")`. The `empty` structure is in
  `src/gametest/resources/data/<modid>/structure/empty.nbt`. Test classes and methods must be public.
- The run is `gradle --no-daemon --stacktrace runGameTestServer` in the addon folder. `build.gradle` defines the
  `gameTestServer` run with `-Xmx4G` and `neoforge.enabledGameTestNamespaces=<modid>`, and puts MineColonies,
  BlockUI, Structurize and Domum Ornamentum (the pack's CurseForge files) on the runtime classpath.
- Test colonies need a "QuietPlayer" (a packet-dropping ServerPlayer) as an important player, or MineColonies treats
  the colony as inactive. Each addon has its own copy in `src/gametest`.
- Running GameTests on the PC (`gradle runGameTestServer` with JDK 21 and Gradle 8.14.3 on PATH) should work but has
  not been tried there; the first run downloads Minecraft and the MineColonies files.

## Reading GameTest results

In the "In-game tests" job log (`gh run view <run-id> --log` or the `<modid>-gametest-logs` artifact, which holds
`run/logs/latest.log`):
- The summary is near the end: `========= 8 GAME TESTS COMPLETE IN ... ======` followed by either
  `All 8 required tests passed :)` or `1 required tests failed :(` and a list of the failed test names.
- The reason is on a `LogTestReporter` ERROR line: `<test> failed at <pos>! <message>`.
- Each addon logs its own progress with a prefix: `[colonynations-test]`, `[colonyrelations-test]`,
  `[colonyfreight-test]`, and `[colonyfreight-bench]` for the benchmark. Search for the prefix instead of reading
  the whole log. The Colony Nations job also prints its prefix lines into the job log ("Show test log lines").
- Many `NoSuchFileException: /blueprints/minecolonies/...` stack traces and one for `server.properties` appear in
  passing runs too; they are not the failure.

Known failing test (2026-12-06): Colony Nations `toolsandplanting` (batch `colonynations_provision`). It failed on
PR #21's first run (field hoed, nothing planted in 36000 ticks), passed twice after the test was made to start at
dawn (5dfe74d), then failed again on `main` after the Government merge (run 47633419377, f488a42: field never hoed,
stage EMPTY, `plantRequests=0`, with the dawn start in place). Successful runs planted after 23203 to 25839 ticks.
The failing run handed out fewer kits and tool requests than the last passing one (`kits=9, toolRequests=2`
against 13 and 3). It is issue #24 and risk R-G11 in
`mods-src/colonynations/docs/government/risks-and-questions.md`. 14 later runs with farmer diagnostics all passed.
Most likely cause: the farmer fell sick (MineColonies `CitizenDiseaseHandler`, about 3.5% per run) and, with no
hospital in an AI town, never worked again. PR #26 hands sick AI-town citizens their cure and adds a sickness check
to the test; the test logs the farmer's state every 1000 ticks, so another cause would show in the log.

## Colony Freight benchmark

`colonyfreight-bench.yml` runs the same seeded workload on a test colony with the addon off (vanilla couriers) and
in dispatch mode, at a normal and a heavy load. It is long (about 5 minutes per job for a 10-day run), so it only
runs on purpose:
- by hand: `gh workflow run colonyfreight-bench.yml --ref <branch> -f days=10` (PR #18's branch adds `-f repeats=N`);
- or on a push to a `claude/**` branch whose commit message contains `[bench]` (10 days), `[bench-short]` (1 day),
  `[bench-N]` (N days) or, on PR #18's branch, `[bench-xN]` (repeat every mode and load N times, at most 5).
The "Compare" job writes `tools/bench_compare.py`'s comparison to the run summary and to the
`colonyfreight-bench-comparison` artifact. One run per mode is too noisy to judge a 30% change (the same code gave
248.6 to 353.4 s for vanilla); use repeats. Raw numbers are the JSON after `[colonyfreight-bench] {` in each job log.

## Building on the PC

- Needs JDK 21 and Gradle 8.14.3 on PATH. No Gradle wrapper is committed (`checks.yml` forbids `.jar` files,
  which includes `gradle-wrapper.jar`).
- In `mods-src/<modid>/`: `gradle build` (jar in `build/libs/`, tests in `build/reports/tests/`).
- Data checks before pushing, as the workflows run them from the addon folder: `python -I tools/validate_data.py .`
  (Minds and Nations need `pip install jsonschema==4.26.0`; Relations needs no extra package), and for Colony Freight
  `python -I tools/check_data.py .` and `python -I tools/blueprints/gen_blueprints.py . --check`.
- Generated data: rerun the addon's generator in `tools/textgen/` after editing it (see the addon's README).
- Gradle keeps its caches in `%USERPROFILE%\.gradle` (on C:) unless `GRADLE_USER_HOME` points elsewhere.
