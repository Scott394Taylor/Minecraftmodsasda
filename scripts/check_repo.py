"""Repository checks run by CI on every pull request (and locally).

1. Every .json and .toml file under the repo parses.
   Known-unparseable files shipped by upstream mods are listed in
   scripts/parse-allowlist.txt (one repo-relative path per line).
2. pack/manifest.json is a valid CurseForge manifest.
3. No forbidden files are committed (JARs, logs, saves, crash reports,
   launcher account files, obvious secrets).

Exit code 0 = all good, 1 = at least one failure.
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
import tomllib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

FORBIDDEN_SUFFIXES = {".jar", ".log", ".mca", ".dat", ".dat_old", ".zip", ".class"}
FORBIDDEN_PARTS = {"saves", "logs", "crash-reports", "screenshots", "build", ".gradle"}
FORBIDDEN_NAMES = {
    "launcher_accounts.json",
    "launcher_profiles.json",
    "launcher_msa_credentials.bin",
    "usercache.json",
    "usernamecache.json",
    "options.txt",
    ".env",
}
SECRET_RE = re.compile(
    r"(ghp_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|AKIA[0-9A-Z]{16}"
    r"|discord(app)?\.com/api/webhooks/\d+/[\w-]+)"
)


def tracked_files() -> list[Path]:
    out = subprocess.run(
        ["git", "ls-files", "-z"], cwd=ROOT, capture_output=True, check=True
    ).stdout.decode("utf-8")
    return [ROOT / p for p in out.split("\0") if p]


def load_allowlist() -> set[str]:
    f = ROOT / "scripts" / "parse-allowlist.txt"
    if not f.exists():
        return set()
    return {
        line.strip()
        for line in f.read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.startswith("#")
    }


def strip_json_comments(text: str) -> str:
    """Remove // and /* */ comments outside strings (many mods write JSONC)."""
    out, i, n, in_str = [], 0, len(text), False
    while i < n:
        c = text[i]
        if in_str:
            out.append(c)
            if c == "\\" and i + 1 < n:
                out.append(text[i + 1])
                i += 2
                continue
            if c == '"':
                in_str = False
            i += 1
        elif c == '"':
            in_str = True
            out.append(c)
            i += 1
        elif text.startswith("//", i):
            while i < n and text[i] not in "\r\n":
                i += 1
        elif text.startswith("/*", i):
            end = text.find("*/", i + 2)
            i = n if end == -1 else end + 2
        else:
            out.append(c)
            i += 1
    return "".join(out)


def check_parse(files: list[Path], allow: set[str]) -> list[str]:
    errors = []
    for f in files:
        rel = f.relative_to(ROOT).as_posix()
        if rel in allow:
            continue
        try:
            if f.suffix == ".json":
                json.loads(strip_json_comments(f.read_text(encoding="utf-8-sig")))
            elif f.suffix == ".toml":
                tomllib.loads(f.read_text(encoding="utf-8-sig"))
        except Exception as e:  # noqa: BLE001
            errors.append(f"parse: {rel}: {e}")
    return errors


def check_manifest() -> list[str]:
    f = ROOT / "pack" / "manifest.json"
    if not f.exists():
        return ["manifest: pack/manifest.json missing"]
    m = json.loads(f.read_text(encoding="utf-8-sig"))
    errs = []
    if m.get("manifestType") != "minecraftModpack":
        errs.append("manifest: manifestType must be minecraftModpack")
    mc = m.get("minecraft", {})
    if not mc.get("version"):
        errs.append("manifest: minecraft.version missing")
    loaders = mc.get("modLoaders") or []
    if sum(1 for l in loaders if l.get("primary")) != 1:
        errs.append("manifest: exactly one primary mod loader required")
    seen = set()
    for i, entry in enumerate(m.get("files", [])):
        pid, fid = entry.get("projectID"), entry.get("fileID")
        if not isinstance(pid, int) or not isinstance(fid, int) or pid <= 0 or fid <= 0:
            errs.append(f"manifest: files[{i}] needs positive integer projectID/fileID")
        if pid in seen:
            errs.append(f"manifest: duplicate projectID {pid}")
        seen.add(pid)
    return errs


def check_forbidden(files: list[Path]) -> list[str]:
    errs = []
    for f in files:
        rel = f.relative_to(ROOT)
        if f.suffix.lower() in FORBIDDEN_SUFFIXES:
            errs.append(f"forbidden file type: {rel.as_posix()}")
        if f.name.lower() in FORBIDDEN_NAMES:
            errs.append(f"forbidden file: {rel.as_posix()}")
        if FORBIDDEN_PARTS & set(rel.parts[:-1]):
            errs.append(f"forbidden folder: {rel.as_posix()}")
        if f.stat().st_size < 2_000_000:
            try:
                if SECRET_RE.search(f.read_text(encoding="utf-8", errors="ignore")):
                    errs.append(f"possible secret: {rel.as_posix()}")
            except OSError:
                pass
    return errs


def main() -> int:
    files = [f for f in tracked_files() if f.is_file()]
    errors = (
        check_parse([f for f in files if f.suffix in (".json", ".toml")], load_allowlist())
        + check_manifest()
        + check_forbidden(files)
    )
    for e in errors:
        print(e)
    print(f"checked {len(files)} files, {len(errors)} problem(s)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
