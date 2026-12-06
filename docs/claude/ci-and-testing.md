# CI, tests and builds

## Workflows

| Workflow | Addon | Jobs | Artifact |
|---|---|---|---|
| `colonyminds.yml` | Colony Minds | data validation (`tools/validate_data.py`, needs `jsonschema`), `gradle build` + JUnit | `colonyminds-jar` |
| `colonyrelations.yml` | Colony Relations | data validation, `gradle build` + JUnit; PR #20 adds the "In-game tests" job | `colonyrelations-jar` |
| `colonynations.yml` | Colony Nations | data validation, `gradle build` + JUnit; PR #19 adds the "In-game tests" job | `colonynations-jar` |
| `colonyfreight.yml` | Colony Freight | `tools/check_data.py`, blueprint check, `gradle build compileGametestJava`, then "In-game tests" | `colonyfreight-jar` |
| `colonyfreight-bench.yml` | Colony Freight | vanilla vs dispatch benchmark (see below) | `colonyfreight-bench-*` |
| `colonytrade.yml` (PR #8 only) | Colony Trade | `gradle build` | `colonytrade-jar` |
| `checks.yml` (PR #6 only) | whole repo | JSON/TOML parse, forbidden files (JARs, logs, saves, secrets) | none |

Each addon workflow runs on pull requests that touch `mods-src/<modid>/**` or the workflow file, on pushes to
`main` that touch the addon, and by hand (`workflow_dispatch`). All jobs use Ubuntu, Temurin JDK 21 and Gradle
8.14.3 through `gradle/actions/setup-gradle`.

## GameTests

- The job "In-game tests (GameTest server with MineColonies)" runs `gradle --no-daemon runGameTestServer` in the
  addon folder. GameTest code lives in `src/gametest` and never ships in the jar.
- Logs and reports are uploaded as `<modid>-gametest-logs`. The Colony Nations job also prints its
  `colonynations-test` lines into the job log.
- Start a run by hand: `gh workflow run colonyfreight.yml --ref <branch>`.

## Colony Freight benchmark

`colonyfreight-bench.yml` runs the same seeded workload on a test colony with the addon off (vanilla couriers) and
in dispatch mode, at a normal and a heavy load. It is long, so it only runs on purpose:
- by hand (`workflow_dispatch`, inputs `days` and, on PR #18's branch, `repeats`), or
- on a push to a `claude/**` branch whose commit message contains `[bench]` (10 days), `[bench-short]` (1 day),
  `[bench-N]` (N days) or, on PR #18's branch, `[bench-xN]` (repeat every mode and load N times, at most 5).
The "Compare" job writes `tools/bench_compare.py`'s comparison to the run summary. One run per mode is too noisy
to judge a 30% change; use repeats.

## Reading results

- `gh run list --workflow <file> --branch <branch>`, `gh run view <id> --log-failed`, or the run summary.
- `gh run download <id> -n <artifact>` works on the PC. (The cloud sandbox could not download artifacts, so older
  notes say to read benchmark JSON from the job log after `[colonyfreight-bench] {`; that still works.)

## Building on the PC

- Needs JDK 21 and Gradle 8.14.3 on PATH. No Gradle wrapper is committed (`checks.yml` forbids `.jar` files,
  which includes `gradle-wrapper.jar`).
- In `mods-src/<modid>/`: `gradle build` (jar in `build/libs/`, tests in `build/reports/tests/`).
- `gradle runGameTestServer` and the benchmark download Minecraft and the pack's MineColonies files and run a
  server: treat them as long runs. Scott chose GitHub Actions for long runs on 2026-12-05.
- Gradle keeps its caches in `%USERPROFILE%\.gradle` (on C:) unless `GRADLE_USER_HOME` points elsewhere.
- Python tools: run them with `python -I` (or `python3 -I`) from the addon folder, as the workflows do.
