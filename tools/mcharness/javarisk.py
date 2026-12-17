"""`mch java-risk`: a cheap compile-risk review of a Java change, before CI (CLAUDE.md: 12 of 100 failed CI runs did not compile).

For the `.java` files under `mods-src/` that changed (merge-base of <base> and HEAD against the working tree, plus
untracked files) it reports, as FAIL with file:line:
  * a method that was removed, renamed, lost or gained parameters, and a caller that still uses the old form;
  * a class that was removed or renamed and still referenced; a removed field or constant and a remaining use;
  * an import of a class in the addon's own packages that has no source file (or a static member that is not there);
  * a `package` line that does not match the file path;
  * unbalanced braces, parentheses or brackets (strings, chars, text blocks and comments are ignored).
HEURISTIC, NOT A COMPILER. It reads text with a small tokenizer, not javac. It matches calls by method name and
argument count, never by receiver type, so:
  * a same-arity change of parameter TYPES is only a WARN at each caller (the types are not resolved);
  * when another class declares the same name with a compatible arity, or the name is a very common one, a hit is a
    WARN instead of a FAIL (it may be a call to that other method);
  * inherited members, generics-heavy argument lists, reflection and generated code can hide or fake a hit.
When unsure it prefers a WARN over saying nothing. Passing this does not mean the code compiles.
Python 3.11+, standard library only. Prints OK / WARN / FAIL lines and exits 1 on any FAIL.
"""
from __future__ import annotations

import bisect
import re
import subprocess
from pathlib import Path

SRC_SETS = ("main", "test", "gametest")
COMMON = frozenset("""get set put add remove of equals hashCode toString apply accept run test size id name value values valueOf
create build init tick load save read write contains isEmpty clear compare next parse from copy key type list map index count
getName getId getType getLevel getPos getColony getValue getKey length close start stop reset update execute iterator stream
forEach matches find toList""".split())
MODS = frozenset("public private protected static final abstract synchronized native default strictfp transient volatile sealed".split())
NOT_CALL_WORDS = frozenset("return new else throw case yield assert await do".split())
TYPE_RE = re.compile(r"(?<![\w.$@])(@interface|class|interface|enum|record)\s+([A-Za-z_]\w*)")
IMPORT_RE = re.compile(r"^[ \t]*import[ \t]+(static[ \t]+)?([\w.]+(?:\.\*)?)[ \t]*;", re.M)
PACKAGE_RE = re.compile(r"^[ \t]*package[ \t]+([\w.]+)[ \t]*;", re.M)
IDENT_END = re.compile(r"([A-Za-z_$][\w$]*)\s*$")


# ---------------------------------------------------------------- text helpers
def sanitize(t: str) -> tuple[str, list[tuple[int, str]]]:
    """Blank comments and the inside of string, char and text-block literals (same length, newlines kept).
    Returns (clean text, [(offset, problem)])."""
    out = list(t)
    n = len(t)
    errs: list[tuple[int, str]] = []

    def blank(a, b):
        for k in range(a, min(b, n)):
            if out[k] != "\n":
                out[k] = " "

    i = 0
    while i < n:
        if t.startswith("//", i):
            j = t.find("\n", i)
            j = n if j < 0 else j
            blank(i, j)
            i = j
        elif t.startswith("/*", i):
            j = t.find("*/", i + 2)
            if j < 0:
                errs.append((i, "unterminated comment"))
                blank(i, n)
                i = n
            else:
                blank(i, j + 2)
                i = j + 2
        elif t.startswith('"""', i):
            k = i + 3
            while k < n and not t.startswith('"""', k):
                k += 2 if t[k] == "\\" else 1
            if k >= n:
                errs.append((i, "unterminated text block"))
                blank(i + 3, n)
                i = n
            else:
                blank(i + 3, k)
                i = k + 3
        elif t[i] in "\"'":
            q = t[i]
            k = i + 1
            while k < n and t[k] != q and t[k] != "\n":
                k += 2 if t[k] == "\\" else 1
            if k >= n or t[k] != q:
                errs.append((i, "unterminated string" if q == '"' else "unterminated char literal"))
                blank(i + 1, k)
                i = max(k, i + 1)
            else:
                blank(i + 1, k)
                i = k + 1
        else:
            i += 1
    return "".join(out), errs


class Lines:
    def __init__(self, text: str):
        self.nl = [m.start() for m in re.finditer("\n", text)]

    def of(self, off: int) -> int:
        return bisect.bisect_left(self.nl, off) + 1


def balanced(clean: str, open_at: int) -> int:
    """Index of the bracket closing the one at open_at, or -1."""
    pairs = {"(": ")", "[": "]", "{": "}"}
    stack = []
    for k in range(open_at, len(clean)):
        c = clean[k]
        if c in pairs:
            stack.append(pairs[c])
        elif c in ")]}":
            if not stack or stack.pop() != c:
                return -1
            if not stack:
                return k
    return -1


def bracket_problems(clean: str, lines: Lines) -> list[tuple[int, str]]:
    pairs = {"(": ")", "[": "]", "{": "}"}
    stack: list[tuple[str, int]] = []
    out = []
    for k, c in enumerate(clean):
        if c in pairs:
            stack.append((c, k))
        elif c in ")]}":
            if not stack:
                out.append((k, f"unmatched '{c}'"))
            else:
                o, ok = stack.pop()
                if pairs[o] != c:
                    out.append((k, f"'{c}' closes '{o}' opened at line {lines.of(ok)}"))
    out += [(k, f"'{o}' is never closed") for o, k in stack]
    return out


def split_top(s: str, seps=",") -> list[str]:
    parts, depth, cur = [], 0, []
    for c in s:
        if c in "(<[{":
            depth += 1
        elif c in ")>]}":
            depth -= 1
        if c in seps and depth <= 0:
            parts.append("".join(cur))
            cur = []
        else:
            cur.append(c)
    parts.append("".join(cur))
    return [p for p in parts if p.strip()]


def strip_annotations(h: str) -> str:
    out, i = [], 0
    while i < len(h):
        if h[i] == "@" and not h.startswith("@interface", i):
            j = i + 1
            while j < len(h) and (h[j].isalnum() or h[j] in "._$"):
                j += 1
            k = j
            while k < len(h) and h[k].isspace():
                k += 1
            if k < len(h) and h[k] == "(":
                e = balanced(h, k)
                j = e + 1 if e > 0 else len(h)
            i = j
        else:
            out.append(h[i])
            i += 1
    return "".join(out)


# ---------------------------------------------------------------- declarations
class Sig:
    __slots__ = ("name", "types", "varargs", "private", "ctor")

    def __init__(self, name, types, varargs, private, ctor):
        self.name, self.types, self.varargs, self.private, self.ctor = name, types, varargs, private, ctor

    def key(self):
        return (self.types, self.varargs)

    def accepts(self, n: int) -> bool:
        return n >= len(self.types) - 1 if self.varargs else n == len(self.types)

    def text(self):
        return f"{self.name}({', '.join(self.types)})"


def parse_params(text: str) -> tuple[tuple[str, ...], bool]:
    types, va = [], False
    for part in split_top(strip_annotations(text)):
        part = re.sub(r"\bfinal\b", "", part).strip()
        if "..." in part:
            va = True
        m = re.match(r"(.*?)\s*([A-Za-z_$][\w$]*)\s*$", part, re.S)
        types.append(re.sub(r"\s+", "", m[1] if m else part))
    return tuple(types), va


class TypeInfo:
    def __init__(self, q, simple, kind, line):
        self.q, self.simple, self.kind, self.line = q, simple, kind, line
        self.methods: dict[str, list[Sig]] = {}
        self.fields: dict[str, bool] = {}  # name -> private

    def add_method(self, s: Sig):
        self.methods.setdefault(s.name, []).append(s)


class FileInfo:
    def __init__(self):
        self.package = None
        self.package_line = 0
        self.imports: list[tuple[bool, str, int]] = []
        self.types: dict[str, TypeInfo] = {}


def _field_names(left: str) -> list[str]:
    return [m[1] for p in split_top(left) if (m := IDENT_END.search(p))]


def _member(ti: TypeInfo, header: str):
    h = strip_annotations(header).strip()
    if not h or re.search(r"(?<![\w.$])(class|interface|enum|record)\s+\w+", h) and "=" not in h:
        return
    depth, eq = 0, -1
    for k, c in enumerate(h):
        if c in "(<[":
            depth += 1
        elif c in ")>]":
            depth -= 1
        elif c == "=" and depth <= 0 and h[k - 1:k] not in ("=", "!", "<", ">") and h[k + 1:k + 2] != "=":
            eq = k
            break
    paren = h.find("(")
    words = re.findall(r"[A-Za-z_$][\w$]*", h[: paren if paren >= 0 else len(h)])
    private = "private" in words
    if eq >= 0 and (paren < 0 or eq < paren):
        for n in _field_names(h[:eq]):
            ti.fields[n] = private
        for part in split_top(h[eq + 1:])[1:]:  # `int X = 1, Y = 2;`: the later declarators
            if (mm := re.match(r"\s*([A-Za-z_$][\w$]*)\s*(=|$)", part)):
                ti.fields[mm[1]] = private
        return
    if paren >= 0:
        m = IDENT_END.search(h[:paren])
        if not m or m[1] in NOT_CALL_WORDS or m[1] in ("if", "for", "while", "switch", "catch", "synchronized"):
            return
        end = balanced(h, paren)
        types, va = parse_params(h[paren + 1: end if end > 0 else len(h)])
        before = [w for w in re.findall(r"[A-Za-z_$][\w$]*", h[: m.start()]) if w not in MODS]
        ctor = m[1] == ti.simple and not before
        if ctor or before or m[1] == ti.simple:
            ti.add_method(Sig(m[1], types, va, private, m[1] == ti.simple and not before))
        return
    toks = [w for w in re.findall(r"[A-Za-z_$][\w$]*", h) if w not in MODS]
    if len(toks) >= 2:
        for n in _field_names(re.sub(r"\s+", " ", h)):
            ti.fields[n] = private


def _enum_consts(ti: TypeInfo, text: str):
    for p in split_top(strip_annotations(text)):
        m = re.match(r"\s*([A-Za-z_$][\w$]*)", p)
        if m:
            ti.fields[m[1]] = False


def parse(clean: str) -> FileInfo:
    fi = FileInfo()
    lines = Lines(clean)
    m = PACKAGE_RE.search(clean)
    if m:
        fi.package, fi.package_line = m[1], lines.of(m.start())
    fi.imports = [(bool(m[1]), m[2], lines.of(m.start())) for m in IMPORT_RE.finditer(clean)]
    tm = {}
    for m in TYPE_RE.finditer(clean):
        if m[1] == "record" and not re.match(r"\s*[(<]", clean[m.end():m.end() + 40]):
            continue
        tm[m.start()] = m
    frames: list[dict] = []
    pending = None
    start = 0

    def top_type():
        return frames[-1]["ti"] if frames and frames[-1]["ti"] else None

    for i, c in enumerate(clean):
        if i in tm and pending is None:
            pending = tm[i]
        if c == "{":
            t = top_type()
            if pending is not None:
                outer = next((f["ti"].q for f in reversed(frames) if f["ti"]), None)
                simple = pending[2]
                ti = TypeInfo(f"{outer}.{simple}" if outer else simple, simple, pending[1].lstrip("@"), lines.of(pending.start()))
                fi.types[ti.q] = ti
                if pending[1] == "record":
                    k = pending.end()
                    while k < len(clean) and clean[k] != "(":
                        k += 1
                    e = balanced(clean, k)
                    if e > 0:
                        types, va = parse_params(clean[k + 1:e])
                        ti.add_method(Sig(simple, types, va, False, True))
                        for part in split_top(strip_annotations(clean[k + 1:e])):
                            if (mm := IDENT_END.search(part)):
                                ti.add_method(Sig(mm[1], (), False, False, False))
                                ti.fields[mm[1]] = True
                frames.append({"ti": ti, "consts": ti.kind != "enum"})
                pending = None
                start = i + 1
            else:
                if t is not None and frames[-1]["ti"] is t:
                    hdr = clean[start:i]
                    if t.kind == "enum" and not frames[-1]["consts"]:
                        _enum_consts(t, hdr)
                    else:
                        _member(t, hdr)
                frames.append({"ti": None})
        elif c == "}":
            if frames:
                f = frames.pop()
                if f["ti"] is not None and f["ti"].kind == "enum" and not f["consts"]:
                    _enum_consts(f["ti"], clean[start:i])
            if top_type() is not None:
                start = i + 1
        elif c == ";":
            pending = None
            t = top_type()
            if t is not None and frames[-1]["ti"] is t:
                hdr = clean[start:i]
                if t.kind == "enum" and not frames[-1]["consts"]:
                    _enum_consts(t, hdr)
                    frames[-1]["consts"] = True
                else:
                    _member(t, hdr)
                start = i + 1
    return fi


# ---------------------------------------------------------------- repository access
def git(root: Path, *a: str, check=True) -> str:
    p = subprocess.run(["git", "-C", str(root), *a], capture_output=True, text=True)
    if check and p.returncode != 0:
        raise RuntimeError(f"git {' '.join(a)} failed: {p.stderr.strip()[:200]}")
    return p.stdout


def src_files(root: Path, modid: str | None = None) -> list[Path]:
    out = []
    base = root / "mods-src"
    for addon in sorted(base.iterdir()) if base.is_dir() else []:
        if modid and addon.name != modid:
            continue
        for s in SRC_SETS:
            d = addon / "src" / s / "java"
            if d.is_dir():
                out += sorted(d.rglob("*.java"))
    return out


class Repo:
    """Cached, sanitized view of the current Java sources."""

    def __init__(self, root: Path):
        self.root = root
        self.files = src_files(root)
        self.raw: dict[Path, str] = {}
        self.cache: dict[Path, tuple[str, Lines, FileInfo]] = {}

    def text(self, p: Path) -> str:
        if p not in self.raw:
            self.raw[p] = p.read_text(encoding="utf-8", errors="replace")
        return self.raw[p]

    def view(self, p: Path):
        if p not in self.cache:
            clean, _ = sanitize(self.text(p))
            self.cache[p] = (clean, Lines(clean), parse(clean))
        return self.cache[p]

    def containing(self, word: str) -> list[Path]:
        return [p for p in self.files if word in self.text(p)]

    def rel(self, p: Path) -> str:
        return p.relative_to(self.root).as_posix()


def addon_of(rel: str) -> str:
    return rel.split("/")[1] if rel.startswith("mods-src/") else ""


# ---------------------------------------------------------------- checks
class Report:
    def __init__(self):
        self.items: list[tuple[str, str]] = []
        self._seen = set()

    def add(self, level: str, msg: str):
        if (level, msg) not in self._seen:
            self._seen.add((level, msg))
            self.items.append((level, msg))

    @property
    def fails(self):
        return sum(1 for lv, _ in self.items if lv == "FAIL")


def declared_elsewhere(repo: Repo, name: str, skip: tuple[Path, str], accepts=None) -> list[str]:
    out = []
    for p in repo.containing(name):
        _, _, fi = repo.view(p)
        for q, ti in fi.types.items():
            if (p, q) == skip:
                continue
            for s in ti.methods.get(name, []):
                if not s.ctor and (accepts is None or s.accepts(accepts)):
                    out.append(f"{ti.simple}.{name}")
    return out


def same_name_ctors(repo: Repo, simple: str, skip: tuple[Path, str], n: int) -> list[str]:
    """Other types with the same simple name (nested `Result` records are common) whose constructor accepts n arguments."""
    out = []
    for p in repo.containing(simple):
        for q, ti in repo.view(p)[2].types.items():
            if ti.simple == simple and (p, q) != skip and any(s.ctor and s.accepts(n) for s in ti.methods.get(simple, [])):
                out.append(q)
    return out


def call_sites(repo: Repo, name: str, ctor_of: str | None, only: Path | None = None, owner: str = ""):
    """Yield (path, line, nargs or None when uncertain, kind) for each call of `name` (or `new ctor_of(`)."""
    paths = [only] if only else repo.containing(name if not ctor_of else ctor_of)
    for p in paths:
        clean, lines, _ = repo.view(p)
        if ctor_of:
            rx = re.compile(r"\bnew\s+(?:[\w$]+\s*\.\s*)*" + re.escape(ctor_of) + r"\s*(?:<[^>(){};]*>)?\s*\(")
            for m in rx.finditer(clean):
                yield (p, lines.of(m.start()), *_nargs(clean, m.end() - 1), "call")
            for m in re.finditer(r"\b" + re.escape(ctor_of) + r"\s*::\s*new\b", clean):
                yield (p, lines.of(m.start()), None, "ref")
            continue
        for m in re.finditer(r"([\w$]+)\s*::\s*" + re.escape(name) + r"\b", clean):
            yield (p, lines.of(m.start()), None, "ref" if m[1] == owner else "ref?")
        for m in re.finditer(r"(?<![\w$])" + re.escape(name) + r"\s*\(", clean):
            k = m.start() - 1
            while k >= 0 and clean[k].isspace():
                k -= 1
            if k >= 0 and clean[k] == ".":
                kind = "call"
            elif k >= 0 and (clean[k].isalnum() or clean[k] in "_$>]"):
                w = re.search(r"([\w$]+)$", clean[: k + 1])
                if not (w and w[1] in NOT_CALL_WORDS and w[1] != "new"):
                    continue  # a declaration, or a `new Name(` constructor call
                kind = "call"
            else:
                kind = "call"
            yield (p, lines.of(m.start()), *_nargs(clean, m.end() - 1), kind)


def _nargs(clean: str, open_at: int) -> tuple[int | None]:
    e = balanced(clean, open_at)
    if e < 0:
        return (None,)
    inner = clean[open_at + 1:e]
    if not inner.strip():
        return (0,)
    commas = 0
    d = 0
    for c in inner:
        if c in "([{":
            d += 1
        elif c in ")]}":
            d -= 1
        elif c == "," and d == 0:
            commas += 1
    if commas and "<" in inner:
        return (None,)  # a comma inside generics cannot be told from an argument separator
    return (commas + 1,)


def check_members(repo: Repo, rep: Report, path: Path, old: FileInfo, new: FileInfo):
    rel = repo.rel(path)
    for q, oti in old.types.items():
        nti = new.types.get(q)
        if nti is None:
            continue
        for name, osigs in oti.methods.items():
            nsigs = nti.methods.get(name, [])
            for os_ in osigs:
                if any(os_.key() == n.key() for n in nsigs):
                    continue
                _method_change(repo, rep, path, rel, oti, os_, nsigs)
        for fname, priv in oti.fields.items():
            if fname not in nti.fields:
                _field_removed(repo, rep, path, rel, oti, fname, priv)


def _method_change(repo, rep, path, rel, oti, os_: Sig, nsigs: list[Sig]):
    name = os_.name
    ctor = os_.ctor
    if not nsigs:
        mode = "removed or renamed"
    elif any(os_.accepts(n) and not any(s.accepts(n) for s in nsigs) for n in range(0, 12)):
        mode = "parameter count changed"
    else:
        mode = "parameter types changed"
    what = f"{oti.simple}.{os_.text()}" if not ctor else f"constructor {oti.simple}({', '.join(os_.types)})"
    only = path if os_.private else None
    retyped: dict[str, list[int]] = {}
    for p, line, n, kind in call_sites(repo, name, oti.simple if ctor else None, only, oti.simple):
        loc = f"{repo.rel(p)}:{line}"
        if kind in ("ref", "ref?"):
            lv = "FAIL" if kind == "ref" and mode == "removed or renamed" and not ctor else "WARN"
            rep.add(lv, f"{loc}: method reference to {name}, which may be {what} ({mode})")
            continue
        if n is None:
            rep.add("WARN", f"{loc}: call to {what} ({mode}); argument count not readable, check by hand")
            continue
        if mode == "removed or renamed":
            hit = True
        elif mode == "parameter count changed":
            hit = os_.accepts(n) and not any(s.accepts(n) for s in nsigs)
        else:
            if os_.accepts(n):
                retyped.setdefault(repo.rel(p), []).append(line)
            continue
        if not hit:
            continue
        others = (same_name_ctors(repo, oti.simple, (path, oti.q), n) if ctor
                  else declared_elsewhere(repo, name, (path, oti.q), None if mode == "removed or renamed" else n))
        if others or (name in COMMON and not ctor):
            why = f"another declaration exists ({others[0]})" if others else f"'{name}' is a very common method name"
            rep.add("WARN", f"{loc}: call to {name}({n} args) may be the removed {what} ({mode}); {why}")
        else:
            rep.add("FAIL", f"{loc}: calls {what}, {mode}; still uses the old form ({n} args)")
    for f, ls in retyped.items():  # one line per file, so a retyped helper does not flood the report
        shown = ", ".join(map(str, ls[:8])) + (f" and {len(ls) - 8} more" if len(ls) > 8 else "")
        rep.add("WARN", f"{f}:{ls[0]}: {len(ls)} call(s) of {name} (line {shown}) after its parameter types changed "
                        f"({', '.join(os_.types) or 'none'} -> {'; '.join(', '.join(x.types) for x in nsigs)}); "
                        "types are not resolved, check by hand")


def _field_removed(repo, rep, path, rel, oti: TypeInfo, fname: str, priv: bool):
    caps = fname.upper() == fname
    pool = [path] if priv else repo.files
    for p in pool:
        if fname not in repo.text(p):
            continue
        clean, lines, fi = repo.view(p)
        for m in re.finditer(r"\b" + re.escape(oti.simple) + r"\s*\.\s*" + re.escape(fname) + r"\b(?!\s*\()", clean):
            rep.add("FAIL", f"{repo.rel(p)}:{lines.of(m.start())}: uses {oti.simple}.{fname}, which was removed")
        for m in re.finditer(r"^[ \t]*import[ \t]+static[ \t]+[\w.]*\b" + re.escape(oti.simple) + r"\." + re.escape(fname) + r"[ \t]*;", clean, re.M):
            rep.add("FAIL", f"{repo.rel(p)}:{lines.of(m.start())}: static import of removed {oti.simple}.{fname}")
        if p == path:
            if any(fname in t.fields for t in fi.types.values()):
                continue  # some type in this file still declares that name
            for m in re.finditer(r"(?<![\w$.])" + re.escape(fname) + r"\b(?!\s*\()", clean):
                rep.add("FAIL" if caps else "WARN", f"{repo.rel(p)}:{lines.of(m.start())}: still uses {fname}, which "
                        f"{oti.simple} no longer declares" + ("" if caps else " (may be a local or a parameter)"))
        elif not priv:
            for m in re.finditer(r"\.\s*" + re.escape(fname) + r"\b(?!\s*\()", clean):
                if oti.simple in repo.text(p) and not re.search(r"\b" + re.escape(oti.simple) + r"\s*\.\s*" + re.escape(fname), clean[max(0, m.start() - 40): m.end()]):
                    rep.add("WARN", f"{repo.rel(p)}:{lines.of(m.start())}: '.{fname}' may be the removed field of {oti.simple}")


def check_removed_types(repo: Repo, rep: Report, old: FileInfo, new: FileInfo):
    for q, oti in old.types.items():
        if q in new.types:
            continue
        s = oti.simple
        if any(f"{s}" in repo.text(p) and any(t.simple == s for t in repo.view(p)[2].types.values()) for p in repo.containing(s)):
            continue  # the name still has a declaration somewhere: moved, not removed
        nested = "." in q
        for p in repo.containing(s):
            clean, lines, fi = repo.view(p)
            same_pkg = fi.package == old.package
            wild = any(n == f"{old.package}.*" for _, n, _ in fi.imports)
            for m in re.finditer(r"(?<![\w$])" + re.escape(s) + r"(?![\w$])", clean):
                line = lines.of(m.start())
                imp = any(ln == line and (n.endswith("." + q) or n.endswith("." + s) or ".".join(n.split(".")[-2:]) == q) for _, n, ln in fi.imports)
                qualified = nested and re.search(re.escape(q.rsplit(".", 1)[0]) + r"\s*\.\s*$", clean[max(0, m.start() - 60):m.start()])
                if imp or qualified:
                    rep.add("FAIL", f"{repo.rel(p)}:{line}: references class {q}, which was removed or renamed")
                elif not nested and (same_pkg or wild):
                    rep.add("FAIL", f"{repo.rel(p)}:{line}: uses class {s} from package {old.package}, which was removed or renamed")
                elif nested and same_pkg:
                    rep.add("WARN", f"{repo.rel(p)}:{line}: '{s}' may be the removed nested class {q}")


def own_package(repo: Repo, addon: str) -> str:
    pkgs = [repo.view(p)[2].package for p in repo.files if addon_of(repo.rel(p)) == addon]
    pkgs = [p.split(".") for p in pkgs if p]
    if not pkgs:
        return ""
    pre = pkgs[0]
    for p in pkgs[1:]:
        k = 0
        while k < min(len(pre), len(p)) and pre[k] == p[k]:
            k += 1
        pre = pre[:k]
    return ".".join(pre)


def check_imports(repo: Repo, rep: Report, path: Path, addon_pkg: str, index: dict[str, set[str]]):
    clean, lines, fi = repo.view(path)
    if not addon_pkg:
        return
    for static, name, ln in fi.imports:
        if not (name == addon_pkg or name.startswith(addon_pkg + ".")):
            continue
        loc = f"{repo.rel(path)}:{ln}"
        parts = name.split(".")
        if parts[-1] == "*":
            pkg = ".".join(parts[:-1])
            if pkg not in index and not static:
                rep.add("FAIL", f"{loc}: import {name}: no source package {pkg} in this addon")
            continue
        if static:
            cls, member = ".".join(parts[:-1]), parts[-1]
            if not _class_exists(cls, index):
                rep.add("FAIL", f"{loc}: static import {name}: no source file for {cls}")
            continue
        if not _class_exists(name, index):
            rep.add("FAIL", f"{loc}: import {name}: no source file or nested type with that name")


def _class_exists(fqn: str, index: dict[str, set[str]]) -> bool:
    parts = fqn.split(".")
    for k in range(len(parts), 0, -1):
        pkg, rest = ".".join(parts[: k - 1]), parts[k - 1:]
        quals = index.get(pkg)
        if quals and ".".join(rest) in quals:
            return True
    return False


def type_index(repo: Repo, addon: str) -> dict[str, set[str]]:
    idx: dict[str, set[str]] = {}
    for p in repo.files:
        if addon_of(repo.rel(p)) != addon:
            continue
        fi = repo.view(p)[2]
        if fi.package:
            idx.setdefault(fi.package, set()).update(fi.types)
    return idx


def check_package_path(repo: Repo, rep: Report, path: Path):
    rel = repo.rel(path)
    m = re.match(r"mods-src/[^/]+/src/[^/]+/java/(.*)/[^/]+\.java$", rel)
    fi = repo.view(path)[2]
    if not m:
        return
    want = m[1].replace("/", ".")
    if fi.package is None:
        rep.add("FAIL", f"{rel}:1: no package line; the path says package {want}")
    elif fi.package != want:
        rep.add("FAIL", f"{rel}:{fi.package_line}: package {fi.package} does not match the path (expected {want})")


# ---------------------------------------------------------------- driver
def changed(root: Path, base: str, modid: str | None):
    mb = git(root, "merge-base", base, "HEAD").strip()
    status = git(root, "diff", "--name-status", "--no-renames", mb, "--", "mods-src")
    untracked = git(root, "ls-files", "-o", "--exclude-standard", "--", "mods-src").split("\n")
    items: dict[str, str] = {}
    for ln in status.splitlines():
        st, _, p = ln.partition("\t")
        items[p] = st[0]
    for p in untracked:
        if p:
            items[p] = "A"
    out = {p: s for p, s in items.items() if p.endswith(".java") and (not modid or addon_of(p) == modid)}
    return mb, out


def run(args) -> int:
    root = Path(args.root)
    rep = Report()
    try:
        mb, files = changed(root, args.base, args.modid)
    except RuntimeError as e:
        print(f"FAIL {e}")
        return 1
    repo = Repo(root)
    checked_pkg = checked_br = 0
    indexes: dict[str, tuple[str, dict]] = {}
    for rel, st in sorted(files.items()):
        path = root / rel
        old_text = "" if st == "A" else git(root, "show", f"{mb}:{rel}", check=False)
        if st != "D" and path.exists():
            raw = repo.text(path)
            clean, errs = sanitize(raw)
            lines = Lines(clean)
            for off, msg in errs + bracket_problems(clean, lines):
                rep.add("FAIL", f"{rel}:{lines.of(off)}: {msg}")
            checked_br += 1
            check_package_path(repo, rep, path)
            checked_pkg += 1
            ad = addon_of(rel)
            if ad not in indexes:
                indexes[ad] = (own_package(repo, ad), type_index(repo, ad))
            check_imports(repo, rep, path, *indexes[ad])
        new_fi = repo.view(path)[2] if path.exists() and st != "D" else FileInfo()
        if old_text:
            oclean, _ = sanitize(old_text)
            old_fi = parse(oclean)
            if st == "D" or not path.exists():
                check_removed_types(repo, rep, old_fi, FileInfo())
            else:
                check_members(repo, rep, path, old_fi, new_fi)
                check_removed_types(repo, rep, old_fi, new_fi)
    for lv, msg in rep.items:
        print(f"{lv} {msg}")
    scope = f" in {args.modid}" if args.modid else ""
    print(f"OK java-risk: {len(files)} changed .java file(s){scope} against {args.base} (merge base {mb[:7]}); "
          f"brackets checked in {checked_br}, package paths in {checked_pkg}")
    print("OK note: text heuristic, not javac. Callers are matched by method name and argument count, not receiver type; "
          "same-arity type changes are WARN only. A pass does not prove the code compiles.")
    return 1 if rep.fails else 0


def register(subparsers) -> None:
    from mcharness.ledger import REPO_ROOT
    p = subparsers.add_parser("java-risk", help="compile-risk review of changed Java: stale callers, missing imports, package/path, brackets (heuristic)")
    p.add_argument("--base", default="origin/main", help="compare against the merge base of this ref and HEAD (default origin/main)")
    p.add_argument("--modid", help="only changed files of this addon (callers are still searched in all addons)")
    p.add_argument("--root", default=str(REPO_ROOT))
    p.set_defaults(mc_run=run)
