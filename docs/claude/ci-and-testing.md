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

## Time limits and runner speed (Colony Nations, from 0.34.1)

Three in-game checks assert wall-clock limits: the territory slice (95th percentile under 2 ms with the 500 us
budget), and the events soak (a new day under 25 ms on average, at most 3 of 100 days over 50 ms, the mod's tick under
2 ms on average). GitHub's hosted runners differ in speed from run to run, so the same code passed and failed them on
2026-12-06:

| Run | In-game tests | BoP ranking, 48 factions | Territory mean sample | Territory slice p95 | Soak new day: mean / worst / over 50 ms |
|---|---|---|---|---|---|
| PR #54 (0744ce5), job 146264433009 | 17 of 17 | 4.57 ms | 41.7 us | 579 us | 12.15 ms / 55.33 ms / 1 |
| `main` after #54 (20202a9), job 146267655588 | events soak failed: 4 days over 50 ms | 12.23 ms | 75.8 us | 1 us (86297 slices) | 22.55 ms / 89.31 ms / 4 |
| PR #55 first run (5ea0a52), job 146272937332 | territory failed: p95 2293 us | 7.49 ms | 64.5 us | 2293 us | 16.76 ms / 54.23 ms / 2 |
| PR #55 re-run (same commit), job 146274525035 | 17 of 17 | 8.88 ms | 40.1 us | 647 us | 17.52 ms / 90.15 ms / 2 |

| `main` after #55 (e624d13, same code as the two above), job 146276535204 | events soak failed: 6 days over 50 ms | 11.37 ms | 74.5 us | 1 us (87088 slices) | 24.72 ms / 98.59 ms / 6 |
| PR #56 first run (45e8bea: dawn run spread, limits scaled), job 146278212438 | time limits passed; `toolsandplanting` failed (see below) | 9.41 ms | 62.4 us | 1 us (74877 slices) | 11.69 ms / 189.60 ms / 1 |

(The first two runs are the same code; so are the next three. Read from each job's `[colonynations-test]` lines. Both
push runs on `main` were among the slowest; why push runs would be slower than pull-request runs is not known, and
five runs are too few to say they are.)

What 0.34.1 does about it:

- `src/gametest/.../RunnerSpeed.java` times a fixed piece of work that does not call the mod (40,000 string-keyed
  hash-map merges with a square root and an exponential each, then a sort; the median of 9 runs after a warm-up) and
  turns it into a factor: calibration / `REFERENCE_MICROS`, at least 1, at most 3. Each of the limits above is
  multiplied by the factor measured next to it (territory: when the slices are judged; soak: the slower of the
  calibrations before and after the 100 days). A limit is never tightened. The log line is
  `runner speed: calibration N us against a reference of R us, time limits x F`.
  `REFERENCE_MICROS` is 2900: PR #56's first run logged 2847 us and 2903 us and passed every time limit while ranking
  48 factions in 9.41 ms, so the limits hold as written on a runner of that speed. How well the calibration tracks the
  slow runs is not known yet: no run slower than that one has logged it. Compare the logged factor with the
  `balance of power:` time when a run fails a limit.
- The Balance of Power dawn run no longer sits in the dawn tick: it is spread over the next three ticks
  (`mods-src/colonynations/docs/power/design.md` section 5), which takes it out of the "new day" time.

- With the dawn run spread, that run's new days took 11.69 ms on average (16.76 to 24.72 ms in the three runs before
  it with the same strategy effects), and the mod's mean tick rose from 0.67 to 0.86 ms to 1.02 ms, because the
  Balance of Power work now counts as ticks instead of as the day.
- The territory slice percentile is diluted when the engine waits for the terrain thread: most slices then return at
  once (74,877 slices with a 95th percentile of 1 us in PR #56's first run, against 220 to 356 slices in runs
  without the wait). The test now also logs the 95th percentile of the slices that took 50 us or more. It is not
  asserted yet: assert it once a few runs have logged it.

What this does not do: it is not a retry and it skips nothing. Code that becomes more than three times slower fails on
any runner; code that becomes up to three times slower can pass on a slow runner and fail on a fast one, so the
logged times above are still worth comparing when a change touches a hot path.

`toolsandplanting`, second cause (2026-12-06, PR #56's first run, job 146278212438): the step that makes a citizen
sick failed with "Jay I. Cripps cannot be made sick". The log shows the farmer fell sick by himself earlier in the run
and was handed his cure (`cures=2` before the step). MineColonies' `CitizenDiseaseHandler` (read on branch
`version/1.21` that day; the pack's 1.1.1420 was not re-read) refuses a new disease while `immunityTicks` is above 0,
and `cure()` sets it to 90 minutes of ticks for a citizen cured asleep in a hospital and to half of that otherwise.
The step picked the first healthy citizen every time, the cured farmer, and gave up after 2000 ticks. It now tries
every healthy citizen.

## The three flaky Colony Nations tests (fixed 2026-12-10)

Up to 2026-12-09 three in-game tests caused 30 of the 77 CI jobs that failed in "Run GameTests" (13 of them on `main`).
Counted from the job logs; the data is in the cloud project's `kpi/ci-failures/` folder.

- `toolsandplanting` (17 failures, 15 after PR #26): every one since PR #26 ended with the field hoed (stage HOED, 79
  to 82 farmland), "current field none", colony day 1, at hour about 12,500. Cause, read in MineColonies 1.1.1420: a
  farmer works a field at most once per colony day. `EntityAIWorkFarmer#workAtField` ends the visit when a pass over
  the field is done and calls `BuildingExtensionsModule#resetCurrentExtension`, which records the colony day, and
  `getBuildingExtensionToWorkOn` skips a field worked that day. Hoeing is one pass and planting the next, so planting
  waits for the next colony day (`Colony#checkDayTime` adds a day at dawn). When hoeing ends on the first day, crops
  come after about 24,000 ticks (passing runs: 23,203 to 29,734). In the failing runs MineColonies' afternoon leisure
  (`WANDER_AT_LEISURE_SITE`) stopped hoeing on the first day (for example 43 of 80 blocks by hour 7,462 in job
  147619761365), hoeing ended on the second day, and planting would have come on the third, about 48,000 ticks in,
  after the 36,000-tick limit. Nothing was wrong in Colony Nations. The test now gives the farmer three colony days
  (two to hoe, one to plant) and a tick cap of 74,000 in case the colony day stops counting; its time-out went from
  120,000 to 150,000 ticks.
- `anaifactionfindsandfoundsanoutpostsite` (8 failures): 5 were before the R-O61 fix (founding counted in the search
  tick) or the wood-need pin. After it: one search tick of 59 ms (usual 0.2 to 0.4 ms) and two founding ticks of 12.5
  and 21.4 ms (usual 1 to 2.5 ms), single wall-clock maxima. The test now runs the sliced search and founding 5 times
  (the outpost is taken back with `Outposts.unfound` and the capital reset between runs) and judges the medians
  against the same limits (2 ms and 10 ms, times `RunnerSpeed.factor`). A slicing or founding regression shows in every
  run; a pause hits one.
- `eventsandsoak` (6 failures): "4 (or 6) new days took over 50 ms" while the median day was 10 to 20 ms. The day
  limits now judge each day's CPU time on the server thread (`ThreadMXBean#getCurrentThreadCpuTime` around
  `advanceDays`), which leaves out time the thread waited for the runner or a garbage-collection pause. Mean under 25
  ms (CPU), at most 3 of 100 days over 50 ms (CPU), and a new wall-clock backstop: the median day under 25 ms. Each
  day over 50 ms of wall time is logged with its CPU and garbage-collection time.

Result: PR #192's commit e945238 passed 4 of 4 CI runs (the pull-request run 48442576052 and three manual
runs 48442656569, 48442664322 and 48442672659; 90 of 90 GameTests each). `toolsandplanting` planted after 49,249 ticks
on colony day 2 in the first run, the case that failed before, and after about 26,000 ticks on colony day 1 in the
others. The outpost-site test logged one search tick of 3.045 ms among medians of 0.229 to 0.294 ms, which would have
failed the old single-maximum check. First founding ticks were 1.8 to 2.7 ms and later ones 0.4 to 1.2 ms. In the soak,
6 days went over 50 ms of wall time (57 to 192 ms) at 16 to 31 ms of CPU time with 0 ms of garbage collection, so the
server thread was waiting for the runner, not working or collecting.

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
