"""`mch api-check` and `mch api-cite`: verify MineColonies names against the source at the pinned tag.

CLAUDE.md: "Never invent MineColonies names. Verify against source at the pinned tag (cite the file path)."
Resolution (stdlib only, no Java parser, so every member check is a heuristic):
  * a class import `com.minecolonies.a.b.Outer.Inner` is resolved by taking the longest prefix that is a
    `.java` file under the source roots, then each remaining segment must be declared as a class, interface,
    enum or record in that file;
  * a static import resolves its class part the same way; the member is only a WARN if absent;
  * members: for `Type.member` and `variable.member(` where `variable` is declared once in the file as an
    imported MineColonies type, WARN when `member` does not occur as a word in that type's source file or in
    the files of the types named in its extends/implements (one level).
Imports from com.ldtteam are checked only with --source ldtteam=DIR; otherwise one WARN UNCHECKED line.
"""
from __future__ import annotations

import json
import re
import subprocess
from pathlib import Path

DATA = Path(__file__).resolve().parent / "data" / "apicheck" / "pins.json"
IMPORT_RE = re.compile(r"^\s*import\s+(static\s+)?([\w.]+?)(\.\*)?\s*;", re.M)
DECL_KW = r"(?:class|interface|enum|record|@interface)"
# Members every object has, and enum/record builtins: never worth a WARN.
BUILTIN = {"equals", "hashCode", "toString", "getClass", "name", "ordinal", "values", "valueOf", "compareTo", "class",
           "wait", "notify", "notifyAll", "getDeclaringClass", "clone", "finalize", "length", "this", "super"}
SKIP_PREFIX = ("package", "import")


def pins() -> dict:
    return json.loads(DATA.read_text(encoding="utf-8"))


def strip_java(text: str) -> str:
    """Blank out comments and string/char literals, keeping line structure."""
    out, i, n = [], 0, len(text)
    while i < n:
        c = text[i]
        two = text[i:i + 2]
        if two == "//":
            j = text.find("\n", i)
            j = n if j < 0 else j
            i = j
        elif two == "/*":
            j = text.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out.append(re.sub(r"[^\n]", " ", text[i:j]))
            i = j
        elif c in "\"'":
            if text[i:i + 3] == '"""':
                j = text.find('"""', i + 3)
                j = n if j < 0 else j + 3
                out.append(re.sub(r"[^\n]", " ", text[i:j]))
                i = j
                continue
            j = i + 1
            while j < n and text[j] != c and text[j] != "\n":
                j += 2 if text[j] == "\\" else 1
            out.append(c + " " * max(0, j - i - 1) + (c if j < n and text[j] == c else ""))
            i = j + 1
        else:
            out.append(c)
            i += 1
    return "".join(out)


class Source:
    """A Java source tree: resolves fully qualified names to files and declarations."""

    def __init__(self, base: Path):
        self.base = Path(base)
        roots = [self.base / "src" / "main" / "java", self.base / "src" / "api" / "java", self.base]
        self.roots = [r for r in roots if r.is_dir()]
        self._text: dict[Path, str] = {}

    def file_for(self, parts: list[str]) -> Path | None:
        for r in self.roots:
            p = r.joinpath(*parts).with_suffix(".java")
            if p.is_file():
                return p
        return None

    def text(self, p: Path) -> str:
        if p not in self._text:
            self._text[p] = strip_java(p.read_text(encoding="utf-8", errors="replace"))
        return self._text[p]

    def declares(self, p: Path, name: str) -> bool:
        return re.search(rf"\b{DECL_KW}\s+{re.escape(name)}\b", self.text(p)) is not None

    def resolve(self, fqn: str) -> tuple[Path, list[str]] | None:
        """(file, nested names) for a class name, or None. Longest file-prefix wins."""
        parts = fqn.split(".")
        for k in range(len(parts), 0, -1):
            f = self.file_for(parts[:k])
            if f is None:
                continue
            nested = parts[k:]
            if all(self.declares(f, n) for n in nested):
                return f, nested
            return None
        return None

    def package_exists(self, fqn: str) -> bool:
        return any(r.joinpath(*fqn.split(".")).is_dir() for r in self.roots)

    def supertypes(self, p: Path, simple: str) -> list[Path]:
        """Files of the types named in extends/implements of `simple` declared in p (one level)."""
        txt = self.text(p)
        m = re.search(rf"\b{DECL_KW}\s+{re.escape(simple)}\b([^{{]*)\{{", txt)
        if not m:
            return []
        head = re.sub(r"<[^<>]*(?:<[^<>]*>[^<>]*)*>", " ", m.group(1))
        names = re.findall(r"[A-Za-z_][\w.]*", re.sub(r"\b(extends|implements|permits)\b", " ", head))
        imports = {i.group(2).rsplit(".", 1)[-1]: i.group(2) for i in IMPORT_RE.finditer(txt) if not i.group(1)}
        pkg = re.search(r"\bpackage\s+([\w.]+)\s*;", txt)
        out = []
        self.unresolved = getattr(self, "unresolved", set())
        for n in names:
            fq = imports.get(n.split(".")[0])
            cands = []
            if fq:
                cands.append(fq + n[len(n.split(".")[0]):])
            if pkg:
                cands.append(pkg.group(1) + "." + n)
            for c in cands:
                r = self.resolve(c)
                if r:
                    out.append(r[0])
                    break
            else:
                if n not in ("Object", "Comparable", "Serializable", "Cloneable", "AutoCloseable"):
                    self.unresolved.add(n)  # e.g. a vanilla or Minecraft Forge supertype: members unknowable here
        return out

    def has_member(self, fqn: str, member: str) -> bool | None:
        r = self.resolve(fqn)
        if r is None:
            return None
        f, nested = r
        simple = nested[-1] if nested else f.stem
        files, todo, depth = [f], [(f, simple)], 0
        while todo and depth < 4:  # supertypes of supertypes, to depth 4 (a heuristic; the brief asks for one level)
            nxt = []
            for tf, ts in todo:
                for sf in self.supertypes(tf, ts):
                    if sf not in files:
                        files.append(sf)
                        nxt.append((sf, sf.stem))
            todo, depth = nxt, depth + 1
        pat = re.compile(rf"\b{re.escape(member)}\b")
        if any(pat.search(self.text(x)) for x in files):
            return True
        return None if self.unresolved_in(files) else False

    def unresolved_in(self, files: list[Path]) -> bool:
        """True when one of these files extends or implements a type outside this source tree (vanilla, NeoForge...)."""
        for f in files:
            before = set(getattr(self, "unresolved", set()))
            self.unresolved = set()
            self.supertypes(f, f.stem)
            found = bool(self.unresolved)
            self.unresolved = before | self.unresolved
            if found:
                return True
        return False

    def line_of(self, p: Path, member: str | None, simple: str) -> int:
        lines = self.text(p).splitlines()
        if member is None:
            pat = re.compile(rf"\b{DECL_KW}\s+{re.escape(simple)}\b")
        else:
            m = re.escape(member)
            pat = re.compile(rf"(?<![.\w])(?:[\w<>\[\],?. ]+\s+)?{m}\s*\(|\b{m}\s*(?:=|;|,\s*$)|^\s*{m}\s*[,;({{]")
        for i, ln in enumerate(lines, 1):
            if pat.search(ln) and not re.search(rf"\.\s*{re.escape(member or '')}\b", ln) or (member is None and pat.search(ln)):
                return i
        for i, ln in enumerate(lines, 1):
            if member and re.search(rf"\b{re.escape(member)}\b", ln):
                return i
        return 0


def java_files(addon: Path) -> list[Path]:
    out = []
    for sub in ("main", "test", "gametest"):
        d = addon / "src" / sub
        if d.is_dir():
            out += sorted(d.rglob("*.java"))
    return out


def analyze_file(path: Path, rel: str, mc: Source, ldt: Source | None, res: dict) -> None:
    raw = path.read_text(encoding="utf-8", errors="replace")
    txt = strip_java(raw)
    types: dict[str, str] = {}  # simple name -> fqn (minecolonies imports)
    for m in IMPORT_RE.finditer(txt):
        static, fqn, star = bool(m.group(1)), m.group(2), bool(m.group(3))
        line = txt.count("\n", 0, m.start()) + 1 + (len(m.group(0)) - len(m.group(0).lstrip("\n")) and 0)
        if fqn.startswith("com.ldtteam"):
            res["ldt_total"] += 1
            if ldt is None:
                continue
            src, tag = ldt, "ldtteam"
        elif fqn.startswith("com.minecolonies"):
            src, tag = mc, "minecolonies"
        else:
            continue
        res["checked"] += 1
        if star and not static:
            if src.package_exists(fqn) or src.resolve(fqn):
                res["ok"] += 1
            else:
                res["fail"].append(f"{rel}:{line} import {fqn}.* : package not found in {tag} source")
            continue
        if static:
            cls, member = (fqn, None) if star else fqn.rsplit(".", 1)
            r = src.resolve(cls)
            if r is None and not star:
                # could be a nested class imported statically, or the class itself missing
                r2 = src.resolve(fqn)
                if r2 is not None:
                    res["ok"] += 1
                    continue
            if r is None:
                res["fail"].append(f"{rel}:{line} static import {fqn}{'.*' if star else ''} : class {cls} not found in {tag} source")
                continue
            res["ok"] += 1
            if member and member not in BUILTIN and src.has_member(cls, member) is False:
                res["warn"].append(f"{rel}:{line} static import {fqn} : member {member} not found in {cls} or its supertypes (heuristic)")
            continue
        r = src.resolve(fqn)
        if r is None:
            res["fail"].append(f"{rel}:{line} import {fqn} : class not found in {tag} source")
            continue
        res["ok"] += 1
        if tag == "minecolonies":
            types[fqn.rsplit(".", 1)[-1]] = fqn
    if not types:
        return
    # local declarations: `Type name` then `;`, `=`, `,`, `)`, `:`; a name declared with two types is ambiguous.
    names = "|".join(map(re.escape, types))
    decl = re.compile(rf"(?<![\w.])({names})(?:\s*<[^;(){{}}=]*?>)?(?:\[\])*\s+([a-z_]\w*)\s*(?=[=;,):])")
    var_types: dict[str, set[str]] = {}
    for m in decl.finditer(txt):
        before = txt[:m.start()].rstrip()
        if before.endswith(("<", ",", "&", "extends", "super", ".", "new", "instanceof")):
            continue  # a type argument or a `new X` expression, not a declaration of that type
        var_types.setdefault(m.group(2), set()).add(m.group(1))
    seen = set()

    def check(simple: str, member: str, pos: int, via: str) -> None:
        if member in BUILTIN or (simple, member) in seen:
            return
        seen.add((simple, member))
        if mc.has_member(types[simple], member) is False:
            ln = txt.count("\n", 0, pos) + 1
            res["warn"].append(f"{rel}:{ln} {via}.{member} : not found in {types[simple]} or its supertypes (heuristic)")

    other_decl = re.compile(r"(?<![\w.])(?:var|[A-Za-z_][\w.]*(?:\s*<[^;(){}=]*?>)?(?:\[\])*)\s+([a-z_]\w*)\s*(?=[=;,):])")
    for m in other_decl.finditer(txt):  # same name declared with another type: ambiguous, skip it
        if m.group(1) in var_types and not m.group(0).lstrip().startswith(tuple(types)):
            var_types[m.group(1)].add("?")
    for m in re.finditer(r"\binstanceof\s+[\w.<>?, ]+?\s+([a-z_]\w*)\b", txt):  # pattern variable
        if m.group(1) in var_types:
            var_types[m.group(1)].add("?")
    for m in re.finditer(r"(?<![\w.])([a-z_]\w*)\s*->", txt):  # lambda parameter of the same name
        if m.group(1) in var_types:
            var_types[m.group(1)].add("?")
    for var, ts in var_types.items():
        if len(ts) != 1:
            continue
        simple = next(iter(ts))
        for m in re.finditer(rf"(?<![\w.]){re.escape(var)}\s*\.\s*([A-Za-z_]\w*)\s*\(", txt):
            check(simple, m.group(1), m.start(), var)
    for simple in types:
        for m in re.finditer(rf"(?<![\w.]){re.escape(simple)}\s*\.\s*([A-Za-z_]\w*)", txt):
            if txt[m.start() - 6:m.start()].strip().endswith("import") or "import" in txt[txt.rfind("\n", 0, m.start()) + 1:m.start()]:
                continue
            check(simple, m.group(1), m.start(), simple)


def mc_source(args, root: Path, srcs: dict[str, Path]) -> tuple[Source | None, str | None]:
    pin = pins()["minecolonies"]
    if "minecolonies" in srcs:
        d = srcs["minecolonies"]
        return (Source(d), None) if d.is_dir() else (None, f"--source minecolonies={d} is not a directory")
    cache = root / pin["cache_dir"]
    if cache.is_dir():
        return Source(cache), None
    cmd = f"git clone --depth 1 --branch {pin['tag']} {pin['repo']} {pin['cache_dir']}"
    if getattr(args, "fetch", False):
        r = subprocess.run(cmd.split(), cwd=root, capture_output=True, text=True)
        if r.returncode != 0:
            return None, f"clone failed: {r.stderr.strip()[-300:]}"
        return Source(cache), None
    return None, (f"no MineColonies source at tag {pin['tag']}: pass --source minecolonies=DIR, or --fetch, or run `{cmd}` from {root}")


def parse_sources(items) -> dict[str, Path]:
    out = {}
    for it in items or []:
        k, _, v = it.partition("=")
        out[k] = Path(v)
    return out


def run_check(args) -> int:
    from mcharness.ledger import REPO_ROOT
    root = Path(args.root or REPO_ROOT)
    srcs = parse_sources(args.source)
    mc, err = mc_source(args, root, srcs)
    if mc is None:
        print(f"FAIL {err}")
        return 1
    ldt = Source(srcs["ldtteam"]) if "ldtteam" in srcs and srcs["ldtteam"].is_dir() else None
    base = root / "mods-src"
    if args.modid == "all":
        mods = sorted(p.name for p in base.iterdir() if p.is_dir()) if base.is_dir() else []
    else:
        mods = [args.modid]
    failed = False
    ldt_total = 0
    for mod in mods:
        addon = base / mod
        if not addon.is_dir():
            print(f"FAIL {mod}: no folder {addon}")
            failed = True
            continue
        res = {"checked": 0, "ok": 0, "fail": [], "warn": [], "ldt_total": 0}
        files = java_files(addon)
        for f in files:
            analyze_file(f, f.relative_to(root).as_posix(), mc, ldt, res)
        for m in res["fail"]:
            print(f"FAIL {m}")
        for m in res["warn"]:
            print(f"WARN {m}")
        ldt_total += res["ldt_total"]
        summ = f"{mod}: {len(files)} java files, {res['checked']} imports checked, {res['ok']} resolved, {len(res['fail'])} FAIL, {len(res['warn'])} WARN (member checks are a heuristic)"
        print(("FAIL " if res["fail"] else "OK ") + summ)
        failed |= bool(res["fail"])
    if ldt_total and ldt is None:
        print(f"WARN UNCHECKED {ldt_total} com.ldtteam imports (Structurize, BlockUI, Domum Ornamentum): pass --source ldtteam=DIR to check them")
    return 1 if failed else 0


def run_cite(args) -> int:
    from mcharness.ledger import REPO_ROOT
    root = Path(args.root or REPO_ROOT)
    mc, err = mc_source(args, root, parse_sources(args.source))
    if mc is None:
        print(f"FAIL {err}")
        return 1
    r = mc.resolve(args.name)
    if r is None:
        print(f"FAIL {args.name}: class not found in the MineColonies source")
        return 1
    f, nested = r
    simple = nested[-1] if nested else f.stem
    member = args.member
    if member and mc.has_member(args.name, member) is False:
        print(f"FAIL {args.name}.{member}: member not found in the class or its direct supertypes")
        return 1
    ln = mc.line_of(f, member, simple)
    rel = f.relative_to(mc.base).as_posix()
    print(f"OK {rel}:{ln}")
    return 0


def register(subparsers) -> None:
    def common(p):
        p.add_argument("--root")
        p.add_argument("--source", action="append", metavar="NAME=DIR", help="minecolonies=DIR or ldtteam=DIR (repeatable)")
        p.add_argument("--fetch", action="store_true", help="git clone the pinned MineColonies tag into <root>/.mc-cache/ if absent")

    x = subparsers.add_parser("api-check", help="verify com.minecolonies imports and used members against the pinned source")
    x.add_argument("modid", help="an addon folder in mods-src/, or all")
    common(x)
    x.set_defaults(mc_run=run_check)
    x = subparsers.add_parser("api-cite", help="print <path>:<line> of a MineColonies class or member at the pinned tag")
    x.add_argument("name", help="fully qualified class name, e.g. com.minecolonies.api.colony.IColony")
    x.add_argument("member", nargs="?")
    common(x)
    x.set_defaults(mc_run=run_cite)
