"""Agent ID grammar (ADR 0001): <tier>-<role>-<DOMAIN>[-<FUNCTION>][-<seq>]."""
from __future__ import annotations

import re
from dataclasses import dataclass

ROLE_BY_TIER = {1: "CC", 2: "WC", 3: "AA", 4: "WA"}
DEFAULT_MODEL_BY_TIER = {3: "sonnet", 4: "haiku"}  # tiers 1-2 are project threads, set by the coordinator
_ID = re.compile(r"^(?P<tier>[1-4])-(?P<role>CC|WC|AA|WA)(?P<codes>(?:-[A-Z]{2,6})*)(?:-(?P<seq>\d{2}))?$")


class AgentIdError(ValueError):
    pass


@dataclass(frozen=True)
class AgentId:
    raw: str
    tier: int
    role: str
    codes: tuple[str, ...]  # (DOMAIN, FUNCTION...) ; empty only for 1-CC
    seq: str | None

    @property
    def domain(self) -> str | None:
        return self.codes[0] if self.codes else None


def parse(agent_id: str) -> AgentId:
    m = _ID.fullmatch(agent_id) if isinstance(agent_id, str) else None
    if not m:
        raise AgentIdError(f"{agent_id!r} does not match <tier>-<role>-<DOMAIN>[-<FUNCTION>][-<seq>] (ADR 0001)")
    tier, role = int(m["tier"]), m["role"]
    codes = tuple(c for c in m["codes"].split("-") if c)
    if ROLE_BY_TIER[tier] != role:
        raise AgentIdError(f"{agent_id}: tier {tier} must have role {ROLE_BY_TIER[tier]}, not {role}")
    if tier == 1 and (codes or m["seq"]):
        raise AgentIdError(f"{agent_id}: the Central Coordinator is exactly 1-CC")
    if tier > 1 and not codes:
        raise AgentIdError(f"{agent_id}: tiers 2-4 need a DOMAIN code")
    return AgentId(agent_id, tier, role, codes, m["seq"])


def check_parent(child: str, parent: str, depth: int | None = None, deviation: bool = False) -> list[str]:
    """Problems with a child/parent pair. Empty list means fine. 'owner' is the parent of 1-CC only.

    A tier skip (a WC spawning a WA) is accepted at spawn depth 1 (`depth` < 2) and with `deviation`; anywhere else
    it is a problem (ADR 0002). depth=None means unknown depth, so the skip is a problem unless `deviation`.
    """
    c = parse(child)
    if parent == "owner":
        return [] if c.tier == 1 else [f"{child}: only 1-CC reports to the owner"]
    p = parse(parent)
    problems = []
    if p.tier >= c.tier:
        problems.append(f"{child}: parent {parent} must be a higher tier (lower number)")
    elif c.tier - p.tier > 1 and not (deviation or (depth is not None and depth < 2)):
        problems.append(f"{child}: skips a tier under {parent}; allowed only as a documented deviation (ADR 0002)")
    if p.tier > 1 and c.domain != p.domain:
        problems.append(f"{child}: domain {c.domain} differs from parent's {p.domain}")
    return problems


_FUNCTION = re.compile(r"^[A-Z]{2,6}$")


def next_child_id(parent: str, function: str, existing: list[str], tier: int | None = None) -> str:
    """Next free ID under `parent` for a function code.

    tier 3 (default under a WC): `3-AA-<DOMAIN>-<FUNCTION>`; the function is required.
    tier 4 (default under an AA): `4-WA-<codes>[-<FUNCTION>]-<nn>`. Under a WC (flat swarm at spawn depth 1) this is a
    recorded tier skip. `existing` should hold every ID already used, including planned and reserved ones.
    """
    p = parse(parent)
    if p.tier not in (2, 3):
        raise AgentIdError(f"{parent}: only WCs spawn AAs and AAs spawn WAs")
    tier = tier or (3 if p.tier == 2 else 4)
    if tier not in (3, 4) or tier <= p.tier:
        raise AgentIdError(f"{parent}: cannot spawn a tier {tier} agent")
    function = (function or "").strip()
    if tier == 3:
        if not _FUNCTION.match(function):
            raise AgentIdError("a tier 3 ID needs --function, 2-6 capital letters (for example FRT)")
        cid = f"3-AA-{p.domain}-{function}"
        if cid in existing:
            raise AgentIdError(f"{cid} already exists; pick another function code")
        parse(cid)
        return cid
    if function and not _FUNCTION.match(function):
        raise AgentIdError("--function must be 2-6 capital letters")
    base = p.domain if p.tier == 2 else "-".join(p.codes)  # a WC's own function code is not part of its WAs' IDs
    stem = f"4-WA-{base}" + ("" if not function or function in p.codes[1:] else f"-{function}")
    used = {int(e[len(stem) + 1:]) for e in existing if re.fullmatch(re.escape(stem) + r"-\d{2}", e)}
    n = max(used, default=0) + 1
    if n > 99:
        raise AgentIdError(f"no sequence numbers left under {stem}")
    cid = f"{stem}-{n:02d}"
    parse(cid)
    return cid
