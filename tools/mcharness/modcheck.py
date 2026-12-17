"""`mch preflight <modid>|all`: static checks to run on an addon before pushing (CLAUDE.md, "How the addons are built").

Checks (each prints OK, WARN or FAIL lines; exit 1 on any FAIL): pins, version, jars, mixins, reflection, json,
paths, lang, docs. Standard library only; no gradle, no network. Allowlists live in data/modcheck/.
"""
from __future__ import annotations

import json
import re
import subprocess
import tomllib
from pathlib import Path

DATA = Path(__file__).resolve().parent / "data" / "modcheck"
CHECKS = ("pins", "version", "jars", "mixins", "reflection", "json", "paths", "lang", "docs")
VERSION_RE = re.compile(r"^\d+\.\d+\.\d+(-[0-9A-Za-z][0-9A-Za-z.]*)?$")
SEGMENT_RE = re.compile(r"^[a-z0-9_.-]+$")
REFLECTION_TOKENS = ("setAccessible(", "getDeclaredField", "getDeclaredMethod", "Class.forName(", "privateLookupIn",
                     "ObfuscationReflectionHelper")
TRANSLATE_RE = re.compile(r'\b(?:translatable|translatableWithFallback|translatableEscape)\(\s*"((?:[^"\\]|\\.)*)"(\s*\+)?')
MAX_LINES = 15  # detail lines per failing check, then a count


def _load(name: str) -> dict:
    return json.loads((DATA / name).read_text(encoding="utf-8"))


def _props(path: Path) -> dict[str, str]:
    out: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        out[k.strip()] = v.strip()
    return out


def _java(mod: Path):
    base = mod / "src" / "main" / "java"
    return sorted(base.rglob("*.java")) if base.is_dir() else []


def _rel(p: Path, mod: Path) -> str:
    return p.relative_to(mod).as_posix()


def _res(mod: Path) -> Path:
    return mod / "src" / "main" / "resources"


def _capped(level: str, items: list[str], head: str) -> list[tuple[str, str]]:
    out = [(level, f"{head}: {len(items)}")] if items else []
    out += [(level, "  " + i) for i in items[:MAX_LINES]]
    if len(items) > MAX_LINES:
        out.append((level, f"  ... and {len(items) - MAX_LINES} more"))
    return out


def check_pins(mod: Path, opts: dict):
    pins = {k: v for k, v in _load("pins.json").items() if not k.startswith("_")}
    props = _props(mod / "gradle.properties")
    bad = [f"{k} is {props.get(k, '(missing)')}, project pin is {v}" for k, v in pins.items() if props.get(k) != v]
    if not bad:
        return [("OK", f"pins: {len(pins)} pins match pins.json")]
    level = "WARN" if opts.get("allow_pin_change") else "FAIL"
    return [(level, "pins: " + b + (" (allowed by --allow-pin-change)" if level == "WARN" else "")) for b in bad]


def check_version(mod: Path, opts: dict):
    props = _props(mod / "gradle.properties")
    res, out = [], []
    ver = props.get("mod_version", "")
    out.append(("OK", f"version: mod_version {ver}") if VERSION_RE.match(ver)
               else ("FAIL", f"version: mod_version '{ver}' is not MAJOR.MINOR.PATCH[-label]"))
    if props.get("mod_id") == mod.name:
        out.append(("OK", f"version: mod_id {mod.name} equals the folder name"))
    else:
        out.append(("FAIL", f"version: mod_id '{props.get('mod_id')}' differs from folder '{mod.name}'"))
    toml = _res(mod) / "META-INF" / "neoforge.mods.toml"
    if not toml.is_file():
        return out + [("FAIL", "version: META-INF/neoforge.mods.toml is missing")]
    try:
        data = tomllib.loads(toml.read_text(encoding="utf-8"))
    except tomllib.TOMLDecodeError as e:
        return out + [("FAIL", f"version: neoforge.mods.toml does not parse: {e}")]
    ids = [m.get("modId") for m in data.get("mods", [])]
    out.append(("OK", "version: toml modId equals mod_id") if props.get("mod_id") in ids
               else ("FAIL", f"version: toml modId {ids} does not include mod_id '{props.get('mod_id')}'"))
    deps = [d for lst in data.get("dependencies", {}).values() for d in lst]
    out.append(("OK", "version: toml declares a minecolonies dependency") if any(d.get("modId") == "minecolonies" for d in deps)
               else ("FAIL", "version: toml declares no minecolonies dependency"))
    return out


def _tracked_jars(root: Path) -> list[str]:
    try:
        r = subprocess.run(["git", "-C", str(root), "ls-files", "--", "mods-src"], capture_output=True, text=True, timeout=60)
    except (OSError, subprocess.SubprocessError):
        return []
    return [p for p in r.stdout.splitlines() if p.lower().endswith(".jar")] if r.returncode == 0 else []


def check_jars(mod: Path, opts: dict):
    found = [_rel(p, mod) for p in mod.rglob("*") if p.suffix.lower() == ".jar" and p.is_file()
             and "build" not in p.relative_to(mod).parts]
    prefix = f"mods-src/{mod.name}/"
    found += [p[len(prefix):] for p in _tracked_jars(opts["root"]) if p.startswith(prefix) and p[len(prefix):] not in found]
    if found:
        return _capped("FAIL", sorted(found), "jars: .jar files tracked or in the tree (track mods by reference, never commit JARs)")
    return [("OK", "jars: no .jar outside build/")]


def check_mixins(mod: Path, opts: dict):
    allow = _load("mixins.json").get(mod.name, {}).get("configs", {})
    res, bad, listed = _res(mod), [], set()
    n = 0
    for cfg in sorted(res.rglob("*.mixins.json")) if res.is_dir() else []:
        n += 1
        rel = _rel(cfg, mod)
        ent = allow.get(rel)
        if ent is None:
            bad.append(f"{rel}: not in mixins.json allowlist; a new Mixin needs Scott's decision")
            continue
        try:
            d = json.loads(cfg.read_text(encoding="utf-8"))
        except ValueError as e:
            bad.append(f"{rel}: does not parse ({e})")
            continue
        for key in ("mixins", "client", "server"):
            for c in d.get(key, []):
                fq = f"{d.get('package', '')}.{c}"
                listed.add(fq)
                if fq not in ent["classes"]:
                    bad.append(f"{rel}: class {fq} not allowlisted; a new Mixin needs Scott's decision")
    for j in _java(mod):
        if "@Mixin(" in j.read_text(encoding="utf-8", errors="replace"):
            fq = _rel(j, mod / "src" / "main" / "java")[:-5].replace("/", ".")
            if fq not in listed:
                allowed = any(fq in e["classes"] for e in allow.values())
                bad.append(f"{fq}: has @Mixin but is {'not listed in a config' if allowed else 'not allowlisted; a new Mixin needs Scott' + chr(39) + 's decision'}")
    if bad:
        return _capped("FAIL", bad, "mixins")
    return [("OK", f"mixins: {n} config(s), all allowlisted")]


def _strip_comment(line: str) -> str:
    s = line.lstrip()
    return "" if s.startswith(("//", "*", "/*")) else line


def check_reflection(mod: Path, opts: dict):
    allowed = {(a["addon"], a["file"], a["token"]) for a in _load("reflection.json")["allowed"]}
    seen, bad = set(), []
    for j in _java(mod):
        rel = _rel(j, mod)
        text = "\n".join(_strip_comment(line) for line in j.read_text(encoding="utf-8", errors="replace").splitlines())
        for t in REFLECTION_TOKENS:
            if t in text:
                key = (mod.name, rel, t)
                seen.add(key)
                if key not in allowed:
                    bad.append(f"{rel}: {t} (no reflection into MineColonies; bring it to Scott as a decision)")
    if bad:
        return _capped("FAIL", bad, "reflection: new uses")
    return [("OK", f"reflection: {len(seen)} allowlisted use(s), no new use")]


def _dupe_hook(pairs):
    seen = set()
    for k, _ in pairs:
        if k in seen:
            raise ValueError(f"duplicate key '{k}'")
        seen.add(k)
    return dict(pairs)


def check_json(mod: Path, opts: dict):
    res = _res(mod)
    files = sorted(res.rglob("*.json")) if res.is_dir() else []
    bad = []
    for f in files:
        try:
            json.loads(f.read_text(encoding="utf-8"), object_pairs_hook=_dupe_hook)
        except (ValueError, OSError) as e:
            bad.append(f"{_rel(f, mod)}: {e}")
    return _capped("FAIL", bad, "json: files that do not parse or have duplicate keys") if bad else [("OK", f"json: {len(files)} files parse, no duplicate keys")]


def check_paths(mod: Path, opts: dict):
    res = _res(mod)
    bad, n = [], 0
    for top in ("assets", "data"):
        base = res / top
        if not base.is_dir():
            continue
        for p in sorted(base.rglob("*")):
            rel = p.relative_to(res)
            if p.is_file():
                n += 1
            for seg in rel.parts[1:]:
                if not SEGMENT_RE.match(seg):
                    bad.append(f"{rel.as_posix()}: segment '{seg}' is outside [a-z0-9_.-]")
                    break
    return _capped("FAIL", bad, "paths: resource paths outside [a-z0-9_.-]") if bad else [("OK", f"paths: {n} resource files under assets/ and data/ are valid")]


def lang_keys_used(mod: Path) -> dict[str, list[str]]:
    """Literal translation keys in the mod's namespace passed to Component.translatable and friends (key -> files).
    A literal followed by `+` is a prefix, not a key, and is skipped."""
    ns = mod.name + "."
    used: dict[str, list[str]] = {}
    for j in _java(mod):
        for m in TRANSLATE_RE.finditer(j.read_text(encoding="utf-8", errors="replace")):
            if m.group(2) or not m.group(1).startswith(ns):
                continue
            used.setdefault(m.group(1), []).append(_rel(j, mod))
    return used


def check_lang(mod: Path, opts: dict):
    lang = _res(mod) / "assets" / mod.name / "lang" / "en_us.json"
    try:
        have = json.loads(lang.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        return [("FAIL", f"lang: cannot read {_rel(lang, mod)}: {e}")]
    used = lang_keys_used(mod)
    missing = sorted(k for k in used if k not in have)
    if not missing:
        return [("OK", f"lang: {len(used)} literal keys all in en_us.json")]
    level = "FAIL" if opts.get("strict_lang") else "WARN"
    return _capped(level, [f"{k} (first used in {used[k][0]})" for k in missing],
                   f"lang: translation keys missing from en_us.json (of {len(used)} used; FAIL only with --strict-lang)")


def check_docs(mod: Path, opts: dict):
    ver = _props(mod / "gradle.properties").get("mod_version", "")
    files = sorted((mod / "docs").rglob("*.md")) if (mod / "docs").is_dir() else []
    if (mod / "README.md").is_file():
        files.append(mod / "README.md")
    for f in files:
        if ver and ver in f.read_text(encoding="utf-8", errors="replace"):
            return [("OK", f"docs: mod_version {ver} mentioned in {_rel(f, mod)}")]
    return [("WARN", f"docs: mod_version {ver} is not mentioned under docs/ or README.md")]


FUNCS = {"pins": check_pins, "version": check_version, "jars": check_jars, "mixins": check_mixins,
         "reflection": check_reflection, "json": check_json, "paths": check_paths, "lang": check_lang, "docs": check_docs}


def run_checks(root: Path, target: str, only=None, allow_pin_change=False, strict_lang=False) -> list[dict]:
    """Return result rows {addon, check, level, message}."""
    src = root / "mods-src"
    if target == "all":
        mods = sorted(p for p in src.iterdir() if (p / "gradle.properties").is_file()) if src.is_dir() else []
    else:
        mods = [src / target] if (src / target / "gradle.properties").is_file() else []
        if not mods:
            return [{"addon": target, "check": "target", "level": "FAIL", "message": f"no mods-src/{target}/gradle.properties"}]
    opts = {"root": root, "allow_pin_change": allow_pin_change, "strict_lang": strict_lang}
    rows = []
    for mod in mods:
        for name in only or CHECKS:
            try:
                results = FUNCS[name](mod, opts)
            except Exception as e:  # a check that crashes is a FAIL, never a silent pass
                results = [("FAIL", f"{name}: check crashed: {type(e).__name__}: {e}")]
            rows += [{"addon": mod.name, "check": name, "level": lv, "message": msg} for lv, msg in results]
    return rows


def run(args) -> int:
    from mcharness.ledger import REPO_ROOT
    root = Path(args.root) if getattr(args, "root", None) else REPO_ROOT
    only = args.only or None
    rows = run_checks(root, args.target, only, args.allow_pin_change, args.strict_lang)
    if args.json:
        print(json.dumps(rows, indent=2))
    else:
        for r in rows:
            print(f"{r['level']:<4} [{r['addon']}] {r['message']}")
        fails = sum(r["level"] == "FAIL" for r in rows)
        warns = sum(r["level"] == "WARN" for r in rows)
        print(f"{'FAIL' if fails else 'OK'} preflight {args.target}: {fails} FAIL, {warns} WARN")
    return 1 if any(r["level"] == "FAIL" for r in rows) else 0


def register(subparsers) -> None:
    p = subparsers.add_parser("preflight", help="static addon checks before pushing (pins, version, jars, mixins, reflection, json, paths, lang, docs)")
    p.add_argument("target", help="an addon folder name under mods-src/, or 'all'")
    p.add_argument("--only", action="append", choices=CHECKS, help="run only this check (repeatable)")
    p.add_argument("--json", action="store_true", help="print results as JSON")
    p.add_argument("--allow-pin-change", action="store_true", help="pin mismatches are WARN, not FAIL")
    p.add_argument("--strict-lang", action="store_true", help="missing translation keys are FAIL, not WARN")
    p.add_argument("--root", help="repository root (default: this repository)")
    p.set_defaults(mc_run=run)
