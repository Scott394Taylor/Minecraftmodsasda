---
name: mc-crash-triage
description: Find the cause of a game crash, a failing GameTest or an error in latest.log for the CurseForge instance or an addon, and pick the least invasive fix. Use when Scott reports a crash, a log shows ERROR or Exception lines, or a CI GameTest fails.
when_to_use: A crash report, latest.log, GameTest failure or CI run needs a cause before anyone changes code or the instance.
---

# Crash and failure triage

Order of work, from Scott's charter (`docs/claude/charter.md`, workflow for crashes), applied to this project:

1. **Collect before relaunching.** On the PC (through Remote Control, never from the cloud): copy `logs/latest.log`
   and the newest file in `crash-reports/` of the instance Scott names ("MineColonies Addons Test" since 2026-12-08)
   into the thread or the issue, because the next launch overwrites `latest.log`. Never read launcher account files.
2. **Read top-down.** The first `Caused by`, the mod named in the stack trace, the suspected mods list. Search the log
   for `ERROR` and `Exception` lines rather than reading it whole (`grep -n "ERROR\|Exception" latest.log | head`).
   A Haiku `mc-qa-analyst` can do this pass and return the first cause with its line.
3. **CI failures:** `python3 tools/mch.py ci-triage <run-id>` classifies the run and marks known flaky tests.
4. **Known issue?** Check `docs/claude/handoff.md`, the addon's `.claude/rules/<modid>.md`, open issues
   (`gh api "repos/Scott394Taylor/Minecraftmodsasda/issues?state=open"`) and the suspected mod's issue tracker.
5. **Reproduce** in a copy of the instance, or with a GameTest in the addon's `src/gametest`. If the cause is unclear,
   bisect: disable half the non-library mods, test, repeat on the half that crashes (on the PC, after a backup).
6. **Fix by the least invasive route**, in this order: a config change; a version pin or rollback; a compatibility
   mod or script; a patch in our own addon code (`.claude/skills/mc-mod-change/SKILL.md`). Never edit another mod's
   code or jar.
7. **Record it.** An issue with type (crash or bug) and priority (P0 crash on launch or world corruption, P1 crash in
   play or broken progression, P2 bug with a workaround, P3 polish), the cause with its evidence, and the fix PR.

Stop and ask Scott before deleting, replacing or converting a world, changing the Minecraft or NeoForge version, or
adding a mod (CLAUDE.md). Back up before any change to the instance.
