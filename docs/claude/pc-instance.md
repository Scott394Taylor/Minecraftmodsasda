# The CurseForge instance on Scott's PC

Read this before you change anything in the instance. The charter's rules on backups and approvals apply
(`docs/claude/charter.md`).

## Paths (as of 2026-12-06)

| What | Path |
|---|---|
| Instance | `C:\Users\Scott\curseforge\minecraft\Instances\Arcanus Ex Machina` |
| Mods | `...\Arcanus Ex Machina\mods` |
| Test world | `...\Arcanus Ex Machina\saves\TEST` |
| An addon's server config | `...\saves\TEST\serverconfig\<modid>-server.toml` |
| Backups | `C:\Users\Scott\curseforge\backups\Arcanus Ex Machina\` |
| GitHub CLI | `C:\Program Files\GitHub CLI\gh.exe` (installed and signed in on 2026-12-02) |

The instance runs NeoForge 21.1.268 on Minecraft 1.21.1. Changing either needs Scott's approval.

## Before touching the instance

1. Make sure Minecraft is not running: no Java process running `net.minecraft.client.main.Main`, and
   `saves\TEST\session.lock` is not locked.
2. Check free space. Drive C: has run out of space once (0 MB free); on 2026-12-05 it had about 99.6 GB free.
   Drive E: has several TB free. The TEST world was about 2.2 GB on 2026-12-05.
3. Take a backup (below).

## Backups

- Make a dated folder under the backups path, named like `<modid>-install-<yyyymmdd-hhmm>` or
  `<modid>-update-<yyyymmdd-hhmm>`.
- Copy in everything you will touch: the old jar, the mod's server config (and any `.bak` files next to it), the
  mod's world data (for example `saves\TEST\data\colonynations.dat`), and the whole TEST world when a new version
  may change saved data. The charter says to back up `saves/` before every launch that uses a new mod version.
- The charter says keep the last 5 backups. Pruning is waiting on Scott (see `project-status.md`), so don't delete
  any backup without his OK.

## Installing an in-house build

1. Find the CI run that built the version you want, then download its artifact, for example
   `gh run download <run-id> -R Scott394Taylor/Minecraftmodsasda -n colonynations-jar -D <temp folder>`.
2. Note the jar's size and SHA-256 (`Get-FileHash <jar> -Algorithm SHA256` in PowerShell).
3. Back up as above.
4. Move the old jar of the same mod to `<backup folder>\removed-from-mods` (never delete it), then copy the new jar
   into `mods`. Keep exactly one jar per mod in `mods`, and check its SHA-256 there.
5. Tell Scott what changed and what to try in game.

Rules learned on this PC:
- Removing or replacing a jar in `mods` needs Scott's own go-ahead. A request relayed by another agent was not
  enough for the PC's permission check.
- Never downgrade a mod after a newer version has saved the world: the older version may not read the newer data.
- Never edit another mod's JAR. Never read launcher account files.

## Mods disabled by the first audit (2026-12-02)

Structory: Towers 1.0.17 (built for Minecraft 26.x, issue #1), Sentry Mechanical Arm 1.3.7 and a duplicate TaCZ
1.1.8 jar (issue #7), and jadecolonies (needs Domum Ornamentum 1.0.233+, issue #3). Check the issues before
re-enabling any of them.
