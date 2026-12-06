# Working on this project with Claude Code on the PC

Steps for Scott's Windows PC. Install commands are from the Claude Code docs as of 2026-12-06
(https://code.claude.com/docs/en/setup); check there if one fails.

## 1. Install Claude Code

Either use the Claude desktop app's Claude Code (no terminal, https://code.claude.com/docs/en/desktop-quickstart),
or install the command-line version from PowerShell (no Administrator needed):

```powershell
irm https://claude.ai/install.ps1 | iex
```

Or with WinGet: `winget install Anthropic.ClaudeCode` (WinGet installs don't update themselves; run
`winget upgrade Anthropic.ClaudeCode` now and then). Open a new terminal and check with `claude --version`.
Git for Windows is recommended so Claude Code can use its Bash tool; without it Claude Code uses PowerShell.

## 2. Clone the repository

Git and the GitHub CLI are already installed and signed in on this PC (2026-12-02). Drive E: has more free space
than C:, so for example:

```powershell
gh repo clone Scott394Taylor/Minecraftmodsasda E:\Minecraftmodsasda
```

## 3. Optional: local builds

CI already builds every addon. To build on the PC as well, install JDK 21 (Temurin, https://adoptium.net/) and
Gradle 8.14.3 (https://gradle.org/releases/), put both on PATH, then run `gradle build` inside
`mods-src\<modid>`. Long runs (GameTests, benchmarks) stay on GitHub Actions unless Scott decides otherwise.

## 4. Start a session

```powershell
cd E:\Minecraftmodsasda
claude --add-dir "C:\Users\Scott\curseforge\minecraft\Instances\Arcanus Ex Machina"
```

`--add-dir` lets Claude read the CurseForge instance as well as the repo (leave it out for repo-only work; inside a
session, `/add-dir` does the same). Claude Code loads `CLAUDE.md` automatically, and the notes in
`.claude/rules/` load when it works in an addon's folder. A good first prompt:

> Read CLAUDE.md and docs/claude/project-status.md, check the open PRs and issues with gh, and tell me what has
> changed since the snapshot.

## 5. Keep the context current

Local sessions don't see the Claude project's memory or chat. Everything a new session needs belongs in
`CLAUDE.md`, `docs/claude/` or `.claude/rules/`, so ask Claude to update those files (in a PR) whenever you make a
decision or something gets merged or installed.
