"""Validates Colony Nations datapack files against schemas/ and checks cross references.

Run: python3 -I tools/validate_data.py <mod dir>   (needs the jsonschema package)
Checks: schema validity of every folder; references between folders (culture -> names/governments/personalities,
template -> building profiles, project -> treaty, treaty -> treaties); event effect types; every lang key the data
uses exists in en_us.json; at least 20 leader dialogue lines per culture and standing; lang placeholders are %N$s only.
"""
import glob
import json
import math
import os
import re
import sys

import jsonschema

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "textgen"))
from events import EFFECT_TYPES  # noqa: E402

FOLDERS = {
    "cultures": "culture", "governments": "government", "personalities": "personality", "treaties": "treaty",
    "events": "event", "projects": "project", "trade_goods": "trade_good", "building_profiles": "building_profile",
    "settlement_templates": "settlement_template", "name_lists": "name_list", "encounters": "encounter",
    "government_traits": "government_trait", "leader_traits": "leader_trait", "climates": "climate",
    "settlement_roles": "settlement_role", "goals": "goal", "goal_interactions": "goal_interaction",
    "policies": "policy", "leader_lines": "leader_lines",
    "casus_belli": "casus_belli", "war_goals": "war_goal", "peace_terms": "peace_term",
    "government_events": "government_event", "terrain_costs": "terrain_cost", "expansion_drive": "expansion_drive",
    "bop_weights": "bop_weights", "threat_coefficients": "threat_coefficients", "trait_modifiers": "trait_modifiers",
    "strategy_weights": "strategy_weights",
    "outpost_rules": "outpost_rules", "outpost_buildings": "outpost_buildings",
    "traditions": "tradition",
    "wall_styles": "wall_style",
    "outpost_forms": "outpost_forms",
    "customs": "custom",
    "core_buildings": "core_building", "core_unlocks": "core_unlocks",
    "exchange_modes": "exchange_mode", "valuations": "valuation", "price_rules": "price_rules",
    "region_gen": "region_gen", "settlement_tiers": "settlement_tier",
    "governor_offices": "governor_office",
    "decrees": "decree",
    "grievance_rules": "grievance_rule",
    "agendas": "agenda",
    "minor_factions": "minor_faction",
    "crises": "crisis",
    "capture_options": "capture_option",
}
STRATEGIES = ["balance", "bandwagon", "buck_pass", "opportunist", "hegemonic", "seclusion", "accommodate"]
MINISTRIES = ["steward", "works", "marshal", "envoy", "spiritual"]
STANDINGS = ["hostile", "unfriendly", "cold", "neutral", "cordial", "friendly", "allied"]


def delta(weights, virtues):
    """Opinion change of a conversation answer, same formula and rounding as event/Encounters.java."""
    score = sum(weights.get(v, 0.0) for v in virtues)
    return int(math.floor(max(-8.0, min(8.0, 6 * score)) + 0.5))


def load(path):
    with open(path, encoding="utf-8") as fh:
        return json.load(fh)


def captive_exits(g):
    """Government Phase 7: how a government's captives leave besides release (design section 23.4)."""
    return g["captiveLabor"]["exits"] if "captiveLabor" in g else g.get("captiveExits", [])


# MineColonies job ids (api/colony/jobs/ModJobs.java at v1.21.1-1.1.1420: FARMER_ID, MINER_ID, BUILDER_ID) for each kind of
# documented captive work. A guard job is never one of them (spec 01 section 1.5: captives cannot serve as guards).
CAPTIVE_WORK_JOBS = {"farm": {"farmer"}, "mine": {"miner"}, "build": {"builder"}}


def codex_checks(mod_dir, data, lang, need):
    """Realm Ledger XII. Codex (docs/ledger/design.md section 19): every article built from data has its texts and a
    Historical Basis anchor in its module's appendix (Rule 1: no article without sources)."""
    rel_path = os.path.join(mod_dir, "docs", "religion", "historical-basis.md")
    rel = open(rel_path, encoding="utf-8").read() if os.path.exists(rel_path) else ""
    for gid, g in data["governments"].items():
        for suffix in ("", ".model", ".period", ".ruler", ".strengths", ".weaknesses"):
            need(f"colonynations.government.{gid}{suffix}" in lang, f"Codex government {gid}: no lang key colonynations.government.{gid}{suffix}")
        for inst in g.get("institutions", []):
            for suffix in ("", ".desc"):
                need(f"colonynations.institution.{gid}.{inst['id']}{suffix}" in lang, f"Codex government {gid}: no text for institution {inst['id']}{suffix}")
    for tid, t in data["traditions"].items():
        for key in ("name", "generic", "codex"):
            need(t.get(key) in lang, f"Codex faith {tid}: no lang key for {key}")
        need(t.get("basis") and t["basis"] in rel, f"Codex faith {tid}: Historical Basis anchor {t.get('basis')} not in {rel_path}")


def government_checks(mod_dir, data, lang, need):
    """Government v2 (spec 01): counts, Historical Basis citations, the jizya and captive-labour rules, lang keys."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    need(basis, f"missing {basis_path}")
    need(len(data["governments"]) >= 13, f"only {len(data['governments'])} governments (spec: 13)")
    need(len(data["government_traits"]) >= 16, f"only {len(data['government_traits'])} government traits (spec: 16+)")
    need(len(data["leader_traits"]) >= 12, f"only {len(data['leader_traits'])} leader traits (spec: 12+)")
    need(any(not c["tags"] for c in data["climates"].values()), "no fallback climate (one climate must have no tags)")
    for gid, g in data["governments"].items():
        anchor = g.get("basis")
        need(anchor and f'<a id="{anchor}"></a>' in basis, f"government {gid}: Historical Basis anchor {anchor} not found")
        # Every institution cites a source label that the government's Historical Basis section lists.
        section = basis.split(f'<a id="{anchor}"></a>', 1)[1].split('<a id="basis-', 1)[0] if anchor and f'<a id="{anchor}"></a>' in basis else ""
        for inst in g.get("institutions", []):
            need(f"\n- {inst['source']} " in section, f"government {gid}: institution {inst['id']} cites {inst['source']}, not a source of its basis section")
            need(f"colonynations.institution.{gid}.{inst['id']}" in lang, f"government {gid}: no lang for institution {inst['id']}")
            if inst["id"] == "jizya":
                need(gid == "sultanate", f"government {gid}: the jizya belongs to the Sultanate only (spec 1.5)")
            # Phase 7 part 3b (design section 26): a waiting institution names the module it comes with.
            if inst.get("status") == "waits":
                need(f"colonynations.factions_module.{inst.get('module')}" in lang,
                     f"government {gid}: institution {inst['id']} waits for an unknown module {inst.get('module')}")
            else:
                need("module" not in inst, f"government {gid}: institution {inst['id']} names a module but does not wait")
        if "captiveLabor" in g:
            need(gid in ("jarldom", "polis", "pharaonic_throne"), f"government {gid}: captive labour without a documented basis")
            # Phase 7 part 3 (design 25.3): captive citizens hold only the MineColonies jobs of the documented work.
            work = g["captiveLabor"].get("work")
            jobs = g["captiveLabor"].get("jobs", [])
            need(jobs and set(jobs) <= CAPTIVE_WORK_JOBS.get(work, set()),
                 f"government {gid}: captive jobs {jobs} are not the jobs of {work} work {sorted(CAPTIVE_WORK_JOBS.get(work, set()))}")
            need("captiveExits" not in g, f"government {gid}: captive labour lists its exits itself")
        else:
            need("captiveExits" in g, f"government {gid}: no captiveExits (Government Phase 7: how its captives leave)")
        # Manumission is documented for the Jarldom only (Jarldom S7); release is always possible and never listed.
        need("manumission" not in captive_exits(g) or gid == "jarldom", f"government {gid}: manumission is documented for the Jarldom only")
        need("release" not in captive_exits(g), f"government {gid}: release is always possible and is not listed")
        for c in list(g.get("climates", {})):
            need(c in data["climates"], f"government {gid}: unknown climate {c}")
        for form in g.get("nameForms", []):
            need(f"colonynations.nationform.{form}" in lang, f"government {gid}: missing lang for name form {form}")
        for key in ("", ".ruler", ".ruler_female", ".model", ".period", ".strengths", ".weaknesses"):
            need(f"colonynations.government.{gid}{key}" in lang, f"government {gid}: missing lang key colonynations.government.{gid}{key}")
        for m in MINISTRIES:
            need(f"colonynations.office.{gid}.{m}" in lang, f"government {gid}: no office name for {m}")
        need(f"colonynations.succession.{g.get('succession')}" in lang, f"government {gid}: unknown succession {g.get('succession')}")
        for t in g.get("allowedTreaties", []):
            need(t in data["treaties"], f"government {gid}: unknown treaty {t}")
    kingdoms = [gid for gid, g in data["governments"].items() if "kingdom" in g.get("nameForms", [])]
    need(kingdoms == ["monarchy"], f"the Kingdom name form must belong to the Monarchy only, found {kingdoms}")
    for kind, folder in (("gov_trait", "government_traits"), ("leader_trait", "leader_traits")):
        for tid, t in data[folder].items():
            for key in ("", ".benefit", ".drawback"):
                need(f"colonynations.{kind}.{tid}{key}" in lang, f"{folder} {tid}: missing lang key colonynations.{kind}.{tid}{key}")
            for g in t.get("governments", {}):
                need(g in data["governments"], f"{folder} {tid}: unknown government {g}")
            for c in t.get("climates", {}):
                need(c in data["climates"], f"{folder} {tid}: unknown climate {c}")
            for x in t.get("excludes", []):
                need(x in data[folder], f"{folder} {tid}: excludes unknown trait {x}")
    for cid, c in data["cultures"].items():
        for t in c.get("traitWeights", {}):
            need(t in data["government_traits"], f"culture {cid}: unknown government trait {t}")
    for cid in data["climates"]:
        need(f"colonynations.climate.{cid}" in lang and f"colonynations.climate.{cid}.strain" in lang, f"climate {cid}: missing lang")


def role_checks(data, lang, need):
    """Factions module 02 Phase 3: settlement roles name real buildings and resources, and have lang."""
    resources = {"food", "wood", "stone", "ore", "goods", "luxury"}
    need(sum(1 for r in data["settlement_roles"].values() if r.get("capitalOnly")) == 1, "exactly one capitalOnly role")
    for rid, r in data["settlement_roles"].items():
        for b in list(r["match"]) + list(r["requires"]):
            need(b in data["building_profiles"], f"role {rid}: unknown building {b}")
        for res in r["bonus"]:
            need(res in resources, f"role {rid}: unknown resource {res}")
        need(f"colonynations.role.{rid}" in lang and f"colonynations.role.{rid}.desc" in lang, f"role {rid}: missing lang")


# Spec 02 section 4.1's "build core building" and "fortify" are the build planner's needs (prestige, production, defense).
GOAL_ACTIONS = ["found_settlement", "propose_trade", "send_missionaries", "raid", "demand_tribute", "build_road"]
GOAL_NEEDS = ["food", "housing", "defense", "production", "prestige"]
TERRAIN = ["coastal", "riverine", "island", "mountain", "plains", "forest", "desert", "inland"]


def territory_checks(mod_dir, data, lang, need):
    """Factions module 03 (Territory, docs/territory/design.md): every government has an expansion drive whose tier
    cites the Historical Basis appendix (spec 00 Rule 1), one fallback terrain rule, ocean and river rules, terrain
    names in the lang file."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    for gov in data["governments"]:
        need(gov in data["expansion_drive"], f"government {gov}: no expansion_drive file (spec 03 section 2.5)")
    for gid, d in data["expansion_drive"].items():
        need(gid in data["governments"], f"expansion_drive {gid}: unknown government")
        need(d["basis"] or d.get("unverified"), f"expansion_drive {gid}: tier {d['tier']} cites nothing and is not marked unverified")
        for one in d["basis"]:
            anchor, label = one.split(" ")
            mark = f'<a id="{anchor}"></a>'
            section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
            need(section, f"expansion_drive {gid}: Historical Basis anchor {anchor} not found")
            need(f"\n- {label} " in section, f"expansion_drive {gid}: {anchor} lists no source {label}")
            if anchor not in ("basis-goals", "basis-expansion"):
                need(anchor == f"basis-{gid}", f"expansion_drive {gid}: cites {anchor}, another government's section")
        need(f"| {gid} |" in basis.split('<a id="basis-expansion"></a>', 1)[-1], f"expansion_drive {gid}: no row in Historical Basis section 15")
    rules = data["terrain_costs"]
    fallbacks = [t for t, r in rules.items() if r["type"] == "biome" and not r.get("tags")]
    need(len(fallbacks) == 1, f"terrain_costs: need exactly one biome rule without tags (the fallback), found {fallbacks}")
    need(any(r.get("water") == "ocean" for r in rules.values()), "terrain_costs: no ocean rule")
    need(any(r.get("water") == "river" for r in rules.values()), "terrain_costs: no river rule")
    need(sum(1 for r in rules.values() if r["type"] == "road") <= 1, "terrain_costs: more than one road rule")
    for tid, r in rules.items():
        if r["type"] in ("biome", "depth"):
            need(f"colonynations.terrain.{tid}" in lang, f"terrain_costs {tid}: no lang key colonynations.terrain.{tid}")
        if "maxCost" in r:
            need(r["maxCost"] >= r["cost"], f"terrain_costs {tid}: maxCost below cost")
            need(r.get("slopeFull", 1.5) > r.get("slopeMin", 0), f"terrain_costs {tid}: slopeFull must be above slopeMin")


def overhaul_checks(data, lang, need):
    """Spec 10 Phase 1 (docs/overhaul/design.md 1.1, 14.3): one weights file whose weights add up to 1; biome profiles with
    exactly one fallback and only biome tags Colony Nations already uses (terrain_costs, climates, cultures); region and
    province name parts."""
    gen = data["region_gen"]
    weights = [g for g in gen.values() if g["type"] == "weights"]
    need(len(weights) == 1, f"region_gen: need exactly one weights file, found {len(weights)}")
    for w in weights:
        total = sum(w.get(k, 0) for k in ("flat", "water", "biome", "resources"))
        need(abs(total - 1.0) < 1e-6, f"region_gen weights: flat + water + biome + resources = {total}, not 1")
    biomes = {gid: g for gid, g in gen.items() if g["type"] == "biome"}
    fallbacks = [gid for gid, g in biomes.items() if not g.get("tags")]
    need(len(fallbacks) == 1, f"region_gen: need exactly one biome profile without tags (the fallback), found {fallbacks}")
    need(len(biomes) <= 255, "region_gen: at most 255 biome profiles")
    known = set()
    for r in data["terrain_costs"].values():
        known.update(r.get("tags", []))
    for c in data["climates"].values():
        known.update(c.get("tags", []))
    for c in data["cultures"].values():
        known.update(c.get("biomeTags", {}).keys())
    for gid, g in biomes.items():
        for t in g.get("tags", []):
            need(t in known, f"region_gen {gid}: biome tag {t} is not one Colony Nations already uses (terrain_costs, climates, cultures)")
    kinds = [g.get("kind") for g in gen.values() if g["type"] == "names"]
    need(sorted(kinds) == ["province", "region"], f"region_gen: need one names file each for region and province, found {kinds}")
    # Phase 2 part 2 (design 2.2): one culture file; its resource values name terrain rules that classify chunks.
    culture = [g for g in gen.values() if g["type"] == "culture"]
    need(len(culture) == 1, f"region_gen: need exactly one culture file, found {len(culture)}")
    classifying = {rid for rid, r in data["terrain_costs"].items() if r["type"] in ("biome", "depth")}
    for c in culture:
        for rule in c.get("ruleResources", {}):
            need(rule in classifying, f"region_gen culture: ruleResources names {rule}, not a biome or depth rule of terrain_costs")
        need(set(c.get("ruleResources", {})) == classifying,
             f"region_gen culture: ruleResources should give every biome and depth rule of terrain_costs a value; missing "
             f"{sorted(classifying - set(c.get('ruleResources', {})))}")


def tier_checks(data, lang, need):
    """Spec 10 Phase 3 part 1 (docs/overhaul/design.md 3.1, 3.3): exactly the four site tiers, each named in the lang file;
    hutCap -1 (no cap) or at least 1; outposts keep 05's own cap (-1 here)."""
    tiers = data["settlement_tiers"]
    want = ["faction_capital", "minor", "outpost", "province_capital"]
    need(sorted(tiers) == want, f"settlement_tiers: need exactly {want}, found {sorted(tiers)}")
    for tid, t in tiers.items():
        cap = t.get("hutCap", -1)
        need(cap == -1 or cap >= 1, f"settlement_tiers {tid}: hutCap {cap} must be -1 (no cap) or at least 1")
        need(f"colonynations.overhaul.tier.{tid}" in lang, f"settlement_tiers {tid}: no lang name colonynations.overhaul.tier.{tid}")
        # Phase 3 part 5 (design 3.4): a tier raising walls is walled and builds at least one piece a day.
        lvl = t.get("wallMaxLevel", 0)
        need(lvl == 0 or t.get("walls", False), f"settlement_tiers {tid}: wallMaxLevel {lvl} but walls is false")
        need(lvl == 0 or t.get("wallPiecesPerDay", 0) >= 1, f"settlement_tiers {tid}: wallMaxLevel {lvl} needs wallPiecesPerDay of at least 1")
    if "outpost" in tiers:
        need(tiers["outpost"].get("hutCap", -1) == -1, "settlement_tiers outpost: hutCap must be -1 (05's outpost rules cap outposts)")
        need(tiers["outpost"].get("wallMaxLevel", 0) == 0, "settlement_tiers outpost: wallMaxLevel must be 0 (05's outposts raise their own walls)")


def governor_checks(mod_dir, data, lang, need):
    """Spec 10 Phase 3 part 4 (docs/overhaul/design.md 6 and 6.1): every government has a governor office, and each office
    and specialisation is named in the lang file. Game design: spec 10 is exempt from Rule 1 (design 0.1)."""
    offices = data.get("governor_offices", {})
    for gov in data["governments"]:
        need(gov in offices, f"government {gov}: no governor_offices file (design 6.1: 13 rows)")
    for spec in ["economy", "order", "military", "faith", "growth", "culture"]:
        need(f"colonynations.overhaul.governor.spec.{spec}" in lang, f"governor specialisation {spec}: no lang name")
    for gid, o in offices.items():
        need(gid in data["governments"], f"governor_offices {gid}: not a government id")
        need(f"colonynations.overhaul.governor.office.{o['office']}" in lang, f"governor_offices {gid}: office {o['office']} has no lang name")


def grievance_checks(mod_dir, data, lang, need):
    """Spec 10 Phase 5 part 1 (docs/overhaul/design.md 8.4 and 8.5): one grievance rule per transgression the code knows
    (overhaul/diplomacy/Grievances.java), each with a lang name; only treaty_break has an early multiplier; the two casus
    belli the module grants exist with no incident source; declared friendship is a friendship-system treaty."""
    src = open(os.path.join(mod_dir, "src", "main", "java", "com", "aexm", "colonynations", "overhaul", "diplomacy",
                            "Grievances.java"), encoding="utf-8").read()
    head = src.split("CASUS_BELLI =")[0]
    known = set(re.findall(r'public static final String [A-Z_]+ = "([a-z_]+)";', head))
    rules = data.get("grievance_rules", {})
    need(set(rules) == known, f"grievance_rules: {sorted(rules)} must be exactly the transgressions of Grievances.java {sorted(known)}")
    for gid, g in rules.items():
        need(f"colonynations.overhaul.grievance.{gid}" in lang, f"grievance_rules {gid}: no lang name")
        need(g.get("early", 1) == 1 or gid == "treaty_break", f"grievance_rules {gid}: only treaty_break has an early multiplier")
    need(rules.get("capital_occupied", {}).get("continues") and rules.get("forced_conversion", {}).get("continues"),
         "grievance_rules: capital_occupied and forced_conversion continue (design 8.4)")
    for cid in ("formal_war", "grievances"):
        cb = data["casus_belli"].get(cid)
        need(cb is not None, f"casus_belli {cid}: missing (granted by overhaul/diplomacy)")
        need(cb is None or cb["sources"] == [], f"casus_belli {cid}: granted by overhaul/diplomacy only, needs no source")
    friendship = data["treaties"].get("declared_friendship", {})
    need(friendship.get("system") == "friendship", "treaty declared_friendship: needs system friendship (DiplomacyRules.FRIENDSHIP)")
    access = data["treaties"].get("military_access", {})
    need(access.get("system") == "military_access", "treaty military_access: needs system military_access (Alliances.ACCESS)")
    for tid, t in data["treaties"].items():
        need(t.get("system") in (None, "friendship", "military_access"), f"treaty {tid}: unknown system {t.get('system')}")


def minor_faction_checks(data, lang, need):
    """Spec 10 Phase 6 (docs/overhaul/design.md 9.1): each minor faction template names a known government, a known
    resource and bonuses of the kinds the code knows (data/MinorFactionDef.BONUSES), each with its lang text."""
    kinds = ["influence", "stability", "legitimacy", "emeralds", "defense", "strength", "prices"]
    resources = ["food", "wood", "stone", "ore", "goods", "luxury"]
    minors = data.get("minor_factions", {})
    need(minors, "minor_factions: none")
    for mid, m in minors.items():
        need(m.get("government") in data["governments"], f"minor faction {mid}: unknown government {m.get('government')}")
        need(m.get("resource") in resources, f"minor faction {mid}: unknown resource {m.get('resource')}")
        for part in ("small", "large"):
            b = m.get(part) or {}
            need(b.get("kind") in kinds, f"minor faction {mid}: {part} bonus kind {b.get('kind')} unknown")
            need(f"colonynations.overhaul.minor.bonus.{b.get('kind')}" in lang, f"minor faction {mid}: no lang for bonus {b.get('kind')}")


def crisis_checks(data, lang, need):
    """Spec 10 Phase 6 part 4 (docs/overhaul/design.md 10.3): one crisis type per trigger the code knows
    (data/CrisisDef.TRIGGERS), known agendas, and a lang name for each type and goal."""
    crises = data.get("crises", {})
    triggers = sorted(c.get("trigger") for c in crises.values())
    need(triggers == sorted(["capital", "raze", "holy_city", "runaway"]), f"crises: one type per trigger, found {triggers}")
    for cid, c in crises.items():
        for a in c.get("agendas", []):
            need(a in data.get("agendas", {}), f"crisis {cid}: unknown agenda {a}")
        need(f"colonynations.overhaul.crisis.type.{cid}" in lang, f"crisis {cid}: no lang name")
        need(f"colonynations.overhaul.crisis.goal.{c.get('goal')}" in lang, f"crisis {cid}: no lang for goal {c.get('goal')}")


def capture_checks(data, lang, need):
    """Spec 10 Phase 7 part 2 (docs/overhaul/design.md 12.1): Occupy exists and is open to all, every grievance names a
    rule, every sack government and goal is known, and every option has a lang name and effect line."""
    options = data.get("capture_options", {})
    need("occupy" in options and options["occupy"].get("when") == "all", "capture_options: occupy must exist and be open to all")
    for oid, o in options.items():
        g = o.get("grievance", "")
        need(not g or g in data.get("grievance_rules", {}), f"capture option {oid}: unknown grievance rule {g}")
        for gov in o.get("sackGovernments", []):
            need(gov in data.get("governments", {}), f"capture option {oid}: unknown government {gov}")
        for goal in list(o.get("sackGoals", [])) + list(o.get("aiGoals", {}).keys()):
            need(goal in data.get("goals", {}), f"capture option {oid}: unknown goal {goal}")
        need(f"colonynations.overhaul.capture.option.{oid}" in lang, f"capture option {oid}: no lang name")
        need(f"colonynations.overhaul.capture.effect.{oid}" in lang, f"capture option {oid}: no lang effect line")


def agenda_checks(mod_dir, data, lang, need):
    """Spec 10 Phase 5 part 2 (docs/overhaul/design.md 8.2 and 8.9): exactly one public agenda per goal (02), hidden
    agendas weighted only by known leader traits, every condition one the code knows (overhaul/diplomacy/Agendas.java,
    or treaty:<a treaty>), and every agenda and condition with a lang name and an opinion-modifier name."""
    src = open(os.path.join(mod_dir, "src", "main", "java", "com", "aexm", "colonynations", "overhaul", "diplomacy",
                            "Agendas.java"), encoding="utf-8").read()
    names = dict(re.findall(r'public static final String ([A-Z_]+) = "([a-z_:]+)";', src))
    listed = re.search(r"CONDITIONS = List\.of\(([^)]*)\)", src)
    need(listed is not None, "Agendas.java: CONDITIONS list not found")
    known = {names[c.strip()] for c in listed.group(1).replace("\n", " ").split(",") if c.strip() in names} if listed else set()
    agendas = data.get("agendas", {})
    goals = set(data.get("goals", {}))
    public = [a for a in agendas.values() if a.get("kind") == "public"]
    need(sorted(a.get("goal") for a in public) == sorted(goals),
         f"agendas: one public agenda per goal; goals {sorted(goals)}, public agendas for {sorted(a.get('goal') for a in public)}")
    for aid, a in agendas.items():
        need(f"colonynations.overhaul.agenda.{aid}" in lang, f"agenda {aid}: no lang name")
        need(f"colonynations.overhaul.agenda.modifier.{aid}" in lang, f"agenda {aid}: no opinion-modifier name")
        need(a.get("likes") or a.get("dislikes"), f"agenda {aid}: no condition")
        if a.get("kind") == "hidden":
            need(not a.get("goal"), f"agenda {aid}: a hidden agenda belongs to no goal")
            for t in a.get("traits", {}):
                need(t in data["leader_traits"], f"agenda {aid}: unknown leader trait {t}")
        else:
            need(not a.get("traits"), f"agenda {aid}: a public agenda has no trait weights")
        for c in a.get("likes", []) + a.get("dislikes", []):
            if c.startswith("treaty:"):
                need(c[len("treaty:"):] in data["treaties"], f"agenda {aid}: unknown treaty in {c}")
            else:
                need(c in known, f"agenda {aid}: unknown condition {c} (known: {sorted(known)})")
                need(f"colonynations.overhaul.agenda.cond.{c}" in lang, f"agenda condition {c}: no lang text")
    need("colonynations.overhaul.agenda.cond.treaty" in lang, "agenda condition treaty: no lang text")


def decree_checks(mod_dir, data, lang, need):
    """Spec 10 Phase 4 (docs/overhaul/design.md 7 and 7.1; spec 00 Rule 9): every decree has an upkeep and a drawback
    (Rule 9) and a lang name; a target scope needs a target; a government decree belongs to a known government; the six
    shared decrees of design 7 exist. Game design: spec 10 is exempt from Rule 1 (design 0.1)."""
    decrees = data.get("decrees", {})
    for did in ["tax_collection", "grain_distribution", "keep_the_peace", "muster", "encourage_faith", "public_works"]:
        need(did in decrees and "government" not in decrees[did], f"decrees: shared decree {did} missing or tied to a government (design 7)")
    for did, d in decrees.items():
        u = d["upkeep"]
        need(u["emeralds"] > 0 or u["perPeople"] > 0 or (u["influence"] > 0 and u["influenceEvery"] > 0),
             f"decrees {did}: no upkeep (Rule 9)")
        need(u["influence"] == 0 or u["influenceEvery"] > 0, f"decrees {did}: influence upkeep without influenceEvery")
        need(len(d["drawbacks"]) > 0, f"decrees {did}: no drawback (Rule 9)")
        need(f"colonynations.overhaul.decree.name.{did}" in lang, f"decrees {did}: no lang name")
        keys = list(d["effects"]) + list(d["drawbacks"])
        need(not any(k.endswith("_target") for k in keys) or "target" in d, f"decrees {did}: a _target key needs a target")
        need(not set(d["effects"]) & set(d["drawbacks"]), f"decrees {did}: a key is both an effect and a drawback")
        gov = d.get("government")
        need(gov is None or gov in data["governments"], f"decrees {did}: unknown government {gov}")


def power_checks(data, lang, need):
    """Balance of Power (spec 04): one weight set named default, treaty weights for known treaties in the spec's order."""
    need("default" in data["bop_weights"], "bop_weights: no default.json (spec 04 'Datapack: bop_weights/')")
    for wid, w in data["bop_weights"].items():
        need(sum(w["weights"].values()) > 0, f"bop_weights {wid}: weights add up to 0")
        for tid in w["treatyWeights"]:
            need(tid in data["treaties"], f"bop_weights {wid}: unknown treaty {tid}")
        tw = w["treatyWeights"]
        order = [t for t in ("alliance", "defensive_pact", "non_aggression", "trade_agreement") if t in tw]
        for a, b in zip(order, order[1:]):
            need(tw[a] > tw[b], f"bop_weights {wid}: {a} must weigh more than {b} (spec 04 section 1.1)")
    for p in ("military", "diplomacy", "economics"):
        need(f"colonynations.power.{p}" in lang, f"power: no lang name for pillar {p}")
    # Phase 2: threat coefficients and trait modifiers (spec 04 "Datapack: threat_coefficients/, trait_modifiers/")
    need("default" in data["threat_coefficients"], "threat_coefficients: no default.json (spec 04 'Datapack: threat_coefficients/')")
    for tid, t in data["threat_coefficients"].items():
        need(sum(t["coefficients"].values()) > 0, f"threat_coefficients {tid}: coefficients add up to 0")
        bands = t["intelligence"]
        need(bands["none"] >= bands["envoys"] >= bands["trade"] >= bands["alliance"],
             f"threat_coefficients {tid}: error bands must narrow with intelligence (spec 04 section 2.1)")
        for treaty in t.get("treatyIntelligence", {}):
            need(treaty in data["treaties"], f"threat_coefficients {tid}: unknown treaty {treaty}")
        intent = t.get("intent", {})
        for key in ("goals", "goalsAgainstWeaker"):
            for goal in intent.get(key, {}):
                need(goal in data["goals"], f"threat_coefficients {tid}: unknown goal {goal} in intent.{key}")
                need(f"colonynations.goal.{goal}" in lang, f"threat_coefficients {tid}: goal {goal} has no lang name")
        levels = t.get("levels", {})
        if "significant" in levels and "severe" in levels:
            need(levels["significant"] < levels["severe"], f"threat_coefficients {tid}: significant must be below severe")
        for lv in ("none", "envoys", "trade", "alliance"):
            need(f"colonynations.power.intel.{lv}" in lang, f"power: no lang for intelligence level {lv}")
    for trait, m in data["trait_modifiers"].items():
        known = data["leader_traits"] if m["kind"] == "leader" else data["government_traits"]
        need(trait in known, f"trait_modifiers {trait}: no {m['kind']} trait with that id")
    for sid in STRATEGIES:
        need(f"colonynations.power.strategy.{sid}" in lang, f"power: no lang name for strategy {sid}")
        need(f"colonynations.power.strategy.{sid}.toward" in lang, f"power: no lang phrase for strategy {sid} toward a player")


# MineColonies building ids an outpost may name (api/colony/buildings/ModBuildings.java at v1.21.1-1.1.1420;
# docs/outposts/ground-truth.md section 8.4). tavern and gatehouse are known but never allowed (design 5.4).
OUTPOST_HUTS = {"guardtower", "barracks", "warehouse", "cook", "miner", "simplequarry", "mediumquarry", "largequarry",
                "lumberjack", "fisherman", "builder"}
# Colony Nations' own huts a government's form may add (Phase 5b, design 12.1): the temple (religion/Temples.TYPE) and the
# market (economy/market/MarketHut.TYPE).
OUTPOST_FORM_HUTS = {"cn_temple", "cn_market"}
OUTPOST_FITS = ["supported", "partial", "corrected", "departure", "none"]
OUTPOST_BONUS_KEYS = ["garrison", "sendCap", "link", "coastal", "staging"]
OUTPOST_NEVER = {"tavern", "gatehouse", "townhall", "barrackstower", "postbox", "stash"}
OUTPOST_FAILURES = ["disabled", "ended", "no_capital", "player_faction", "no_parent", "too_far", "too_close", "foreign_territory",
                    "limit", "claimed", "parent_real", "settlers", "materials", "funds", "form"]


def wall_style_checks(mod_dir, data, lang, need):
    """Outposts Phase 2b (design 7.6, 12.2, 14): a generic style exists; every segment path is a file of the jar's pack
    "Colony Nations Walls"; level ids palisade, stone, towers in that order and only the towers level has a tower piece;
    a style that is not generic cites Historical Basis section 18 (spec 00 Rule 1) and names a known culture or
    government; every style and level has a name, and a named level (Phase 5b part 2) its own; a government has at most one
    style."""
    pack_dir = os.path.join(mod_dir, "src", "main", "resources", "blueprints", "colonynations", "walls")
    pack_json = os.path.join(pack_dir, "pack.json")
    pack_name = json.load(open(pack_json, encoding="utf-8"))["name"] if os.path.exists(pack_json) else None
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    mark = '<a id="basis-outposts"></a>'
    section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
    need("generic" in data["wall_styles"] and data["wall_styles"]["generic"].get("generic"), "wall_styles: no generic style")
    for sid, st in data["wall_styles"].items():
        need(st["pack"] == pack_name, f"wall_styles {sid}: pack {st['pack']} is not the jar's walls pack ({pack_name})")
        need([lv["id"] for lv in st["levels"]] == ["palisade", "stone", "towers"], f"wall_styles {sid}: levels must be palisade, stone, towers")
        for lv in st["levels"]:
            need(("tower" in lv["segments"]) == (lv["id"] == "towers"), f"wall_styles {sid}: only the towers level has a tower piece")
            for piece, path in lv["segments"].items():
                need(os.path.isfile(os.path.join(pack_dir, path)), f"wall_styles {sid}: {lv['id']} {piece} {path} is not in the pack")
            need(f"colonynations.wall.level.{lv['id']}" in lang, f"wall level {lv['id']}: no lang text")
            if lv.get("named"):
                need(f"colonynations.wall_style.{sid}.level.{lv['id']}" in lang, f"wall_styles {sid}: level {lv['id']} is named and has no lang text")
        need(f"colonynations.wall_style.{sid}" in lang, f"wall_styles {sid}: no lang text")
        if st.get("generic"):
            need(not st["basis"] and "culture" not in st and "government" not in st, f"wall_styles {sid}: a generic style claims nothing")
            continue
        need(st["basis"], f"wall_styles {sid}: not generic and cites nothing (Historical Basis section 18)")
        need(("culture" in st) != ("government" in st), f"wall_styles {sid}: name exactly one culture or government")
        need(st.get("culture") in data["cultures"] or st.get("government") in data["governments"], f"wall_styles {sid}: unknown culture or government")
        # Phase 5b part 2 (design 12.2): one style per government, and the style name says what the blocks stand for
        if "government" in st:
            same = [o for o, other in data["wall_styles"].items() if other.get("government") == st["government"]]
            need(same == [sid], f"wall_styles {sid}: government {st['government']} has more than one style ({', '.join(same)})")
        for one in st["basis"]:
            anchor, label = one.split(" ")
            need(anchor == "basis-outposts", f"wall_styles {sid}: cites {anchor}, not section 18")
            need(f"\n- {label} " in section, f"wall_styles {sid}: basis-outposts lists no source {label}")


def outpost_form_checks(mod_dir, data, lang, need):
    """Outposts Phase 5b (design 12.1, 14): every government has an outpost form; a form that is available cites
    Historical Basis section 18 (basis-outposts O<n> listed there; spec 00 Rule 1) and one that is not cites nothing, has
    the generic form and no bonus or building; every form has a name, a fit name and a note; a form's buildings are on its
    government's outpost_buildings list; a named wall style exists."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    mark = '<a id="basis-outposts"></a>'
    section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
    forms = data.get("outpost_forms", {})
    for gov in data["governments"]:
        need(gov in forms, f"government {gov}: no outpost_forms file (design 12.1: 13 rows)")
    for gid, f in forms.items():
        need(gid in data["governments"], f"outpost_forms {gid}: not a government id")
        need(f["fit"] in OUTPOST_FITS, f"outpost_forms {gid}: unknown fit {f['fit']}")
        need(f"colonynations.outpost.form.{f['form']}" in lang, f"outpost_forms {gid}: form {f['form']} has no lang name")
        need(f"colonynations.outpost.fit.{f['fit']}" in lang, f"outpost_forms {gid}: fit {f['fit']} has no lang name")
        need(f"colonynations.outpost.form.{gid}.note" in lang, f"outpost_forms {gid}: no note (what the sources document)")
        if f["available"]:
            need(f["basis"], f"outpost_forms {gid}: available and cites nothing (Historical Basis section 18)")
            need(f["fit"] != "none", f"outpost_forms {gid}: available with fit none")
            for one in f["basis"]:
                label = one.split(" ")[1]
                need(f"\n- {label} " in section, f"outpost_forms {gid}: basis-outposts lists no source {label}")
                need(re.search(rf"\b{label}\b", lang.get(f"colonynations.outpost.form.{gid}.note", "")) is not None,
                     f"outpost_forms {gid}: the note does not name its source {label}")
        else:
            need(not f["basis"] and f["form"] == "generic" and not f.get("bonus") and not f.get("buildings"),
                 f"outpost_forms {gid}: a form that is not available is the generic game form with no basis, bonus or building")
        for k in f.get("bonus", {}):
            need(k in OUTPOST_BONUS_KEYS, f"outpost_forms {gid}: unknown bonus {k}")
            need(f"colonynations.outpost.form.effect.{k}" in lang, f"outpost_forms {gid}: bonus {k} has no effect text")
        listed = {e["building"] for e in data["outpost_buildings"].get(gid, {"allowed": []})["allowed"]}
        for b in f.get("buildings", []):
            need(b in OUTPOST_FORM_HUTS, f"outpost_forms {gid}: {b} is not a form hut")
            need(b in listed, f"outpost_forms {gid}: {b} is not on outpost_buildings/{gid}.json")
            need(f"colonynations.outpost.form.effect.building.{b}" in lang, f"outpost_forms {gid}: {b} has no effect text")
        if f.get("wallStyle"):
            need(f["wallStyle"] in data["wall_styles"], f"outpost_forms {gid}: unknown wall style {f['wallStyle']}")
    for gid, g in data["outpost_buildings"].items():
        extra = {e["building"] for e in g["allowed"]} & OUTPOST_FORM_HUTS
        need(not extra or extra <= set(forms.get(gid, {}).get("buildings", [])),
             f"outpost_buildings {gid}: {sorted(extra)} only through the government's outpost form")


def outpost_checks(data, lang, need):
    """Outposts (spec 05; docs/outposts/design.md section 14)."""
    need("default" in data["outpost_rules"], "outpost_rules: no default.json")
    for rid, r in data["outpost_rules"].items():
        need(r["settlers"]["garrison"] + r["settlers"]["builder"] >= 1, f"outpost_rules {rid}: no settlers")
        for t in r["treatiesAllow"]:
            need(t in data["treaties"], f"outpost_rules {rid}: unknown treaty {t}")
    need("default" in data["outpost_buildings"], "outpost_buildings: no default.json")
    for gid, g in data["outpost_buildings"].items():
        need(gid == "default" or gid in data["governments"], f"outpost_buildings {gid}: not a government id or default")
        seen = set()
        for e in g["allowed"]:
            b = e["building"]
            need(b not in OUTPOST_NEVER, f"outpost_buildings {gid}: {b} may not be on an outpost's list (design 5.1, 5.4)")
            need(b in OUTPOST_HUTS or (gid != "default" and b in OUTPOST_FORM_HUTS),
                 f"outpost_buildings {gid}: {b} is not a MineColonies id from ground-truth section 8.4 or a form's own hut")
            need(b not in seen, f"outpost_buildings {gid}: {b} listed twice")
            seen.add(b)
    for f in OUTPOST_FAILURES:
        need(f"colonynations.outpost.fail.{f}" in lang, f"outposts: failure {f} has no lang text")
    for p in ("player", "resource", "defense", "unknown"):
        need(f"colonynations.outpost.purpose.{p}" in lang, f"outposts: purpose {p} has no lang text")
    need("outpost" in data["settlement_roles"] and not data["settlement_roles"]["outpost"].get("assignable", True),
         "outposts: settlement role outpost must exist and not be assignable (design 2.2)")


def strategy_checks(mod_dir, data, lang, need):
    """Balance of Power Phase 3 (spec 04 section 3.1): every government has strategy weights, and a weight other than 1
    cites the Historical Basis appendix (spec 00 Rule 1): section 16 (basis-strategies), the goal sources (basis-goals)
    or the government's own section; a row without any weight carries an UNVERIFIED note."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    for gov in data["governments"]:
        need(gov in data["strategy_weights"], f"government {gov}: no strategy_weights file (spec 04 section 3.1: 13 rows)")
    table = basis.split('<a id="basis-strategies"></a>', 1)[-1] if '<a id="basis-strategies"></a>' in basis else ""
    need(table, "Historical Basis: no section 16 (anchor basis-strategies)")
    for gid, d in data["strategy_weights"].items():
        need(gid in data["governments"], f"strategy_weights {gid}: unknown government")
        weights = d["weights"]
        for sid, w in weights.items():
            if w != 1:
                need(d["basis"].get(sid), f"strategy_weights {gid}: {sid} weighs {w} but cites no Historical Basis source (spec 00 Rule 1)")
        for sid, cites in d["basis"].items():
            need(weights.get(sid, 1) != 1, f"strategy_weights {gid}: basis for {sid}, which has no weight")
            for one in cites:
                anchor, label = one.split(" ")
                mark = f'<a id="{anchor}"></a>'
                section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
                need(section, f"strategy_weights {gid}: Historical Basis anchor {anchor} not found")
                need(f"\n- {label} " in section, f"strategy_weights {gid}: {anchor} lists no source {label}")
                if anchor not in ("basis-goals", "basis-expansion", "basis-strategies"):
                    need(anchor == f"basis-{gid}", f"strategy_weights {gid}: cites {anchor}, another government's section")
            need(f"| {gid} | {sid} |" in table, f"strategy_weights {gid}: no row for {sid} in Historical Basis section 16")
        if not weights:
            need("UNVERIFIED" in (d.get("note") or ""), f"strategy_weights {gid}: no weight and no UNVERIFIED note")
    for trait, m in data["trait_modifiers"].items():
        for sid, v in m.get("strategies", {}).items():
            need(sid in STRATEGIES, f"trait_modifiers {trait}: unknown strategy {sid}")


def goal_checks(mod_dir, data, lang, need):
    """Factions module 02 Phase 4: goals cite the Historical Basis (spec 00 Rule 1), name known ids, and have lang."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    need(len(data["goals"]) >= 10, f"only {len(data['goals'])} goals (spec: at least 10)")
    tags = {t for tr in data["treaties"].values() for t in tr.get("factors", {})}
    raised = set()
    for gid, g in data["goals"].items():
        need(f"colonynations.goal.{gid}" in lang and f"colonynations.goal.{gid}.desc" in lang, f"goal {gid}: missing lang")
        for gov, w in g["governments"].items():
            need(gov in data["governments"], f"goal {gid}: unknown government {gov}")
            if w > 1:
                raised.add(gov)
            if w != 1:
                need(gov in g["basis"], f"goal {gid}: weight {w} for {gov} cites no Historical Basis source (spec 00 Rule 1)")
        for gov, cite in g["basis"].items():
            need(g["governments"].get(gov, 1) != 1, f"goal {gid}: basis for {gov}, which has no weight")
            for one in cite.split("; "):
                anchor, label = one.split(" ")
                mark = f'<a id="{anchor}"></a>'
                section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
                need(section, f"goal {gid}: Historical Basis anchor {anchor} not found")
                need(f"\n- {label} " in section, f"goal {gid}: {anchor} lists no source {label}")
        for key, known in (("climates", data["climates"]), ("terrain", TERRAIN), ("cultures", data["cultures"]),
                           ("govTraits", data["government_traits"]), ("leaderTraits", data["leader_traits"]),
                           ("personalities", data["personalities"]), ("actions", GOAL_ACTIONS), ("factors", tags),
                           ("needs", GOAL_NEEDS)):
            for k in g.get(key, {}):
                need(k in known, f"goal {gid}: unknown {key} id {k}")
    for gov in data["governments"]:
        need(gov in raised, f"government {gov}: no goal it pursues (spec 02: goal weights for all 13 governments)")
    for iid, i in data["goal_interactions"].items():
        need(i["a"] in data["goals"], f"goal interaction {iid}: unknown goal {i['a']}")
        if i.get("target", "goal") == "goal":
            need(i.get("b") in data["goals"], f"goal interaction {iid}: unknown goal {i.get('b')}")
        need(f"colonynations.goal_interaction.{iid}" in lang, f"goal interaction {iid}: missing lang")
        need(f"colonynations.goal_kind.{i['kind']}" in lang, f"goal interaction {iid}: missing lang for kind {i['kind']}")


def policy_checks(mod_dir, data, lang, need):
    """Government Phase 2: 20+ policies, one unique policy per government citing its Historical Basis, known ids, lang."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    need(len(data["policies"]) >= 20, f"only {len(data['policies'])} policies (spec 01 deliverable: 20 or more)")
    unique = set()
    for pid, p in data["policies"].items():
        for key in ("", ".desc", ".effects"):
            need(f"colonynations.policy.{pid}{key}" in lang, f"policy {pid}: missing lang key colonynations.policy.{pid}{key}")
        for g in p.get("goals", {}):
            need(g in data["goals"], f"policy {pid}: unknown goal {g}")
        gov = p.get("government")
        if gov is None:
            need("basis" not in p, f"policy {pid}: a shared policy makes no historical claim, so it has no basis")
            need(p.get("ministry", "leader") != "leader", f"policy {pid}: a shared policy needs a ministry to handle it when delegated")
            continue
        need(p.get("ministry", "leader") == "leader", f"policy {pid}: a unique policy belongs to the sovereign (ministry leader)")
        need(gov in data["governments"], f"policy {pid}: unknown government {gov}")
        unique.add(gov)
        need("basis" in p, f"policy {pid}: a unique policy is a historical claim and needs a Historical Basis source (spec 00 Rule 1)")
        for one in p.get("basis", "").split("; "):
            if " " not in one:
                continue
            anchor, label = one.split(" ")
            mark = f'<a id="{anchor}"></a>'
            section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
            need(section, f"policy {pid}: Historical Basis anchor {anchor} not found")
            need(f"\n- {label} " in section, f"policy {pid}: {anchor} lists no source {label}")
    for gov in data["governments"]:
        need(gov in unique, f"government {gov}: no unique policy (spec 01 section 2.1)")


def leader_line_checks(mod_dir, data, lang, need):
    """Government Phase 3: 30+ lines per government over every context and greeting band; a line naming an institution
    cites that institution's own Historical Basis source (spec 00 Rule 1); trait lines make no claim; lang keys."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    contexts = ["greeting", "accept", "refuse", "demand", "threaten", "war", "peace"]
    for gov, g in data["governments"].items():
        need(gov in data["leader_lines"], f"government {gov}: no leader lines (spec 01 section 5.3)")
    for sid, s in data["leader_lines"].items():
        gov = s.get("government")
        lines = s["lines"]
        for ln in lines:
            need(f"colonynations.leader_line.{sid}.{ln['id']}" in lang, f"leader lines {sid}/{ln['id']}: missing lang key")
            need("band" not in ln or ln["context"] == "greeting", f"leader lines {sid}/{ln['id']}: only greetings have a band")
            need(gov is None or "band" in ln or ln["context"] != "greeting", f"leader lines {sid}/{ln['id']}: a government greeting needs a band")
        if gov is None:
            need(s.get("trait") in data["leader_traits"], f"leader lines {sid}: unknown leader trait {s.get('trait')}")
            need(sid == "trait_" + str(s.get("trait")), f"leader lines {sid}: a trait file is named trait_<trait>")
            for ln in lines:
                need(not ln.get("institutions") and not ln.get("basis"), f"leader lines {sid}/{ln['id']}: trait lines make no historical claim")
            continue
        need(sid == gov and gov in data["governments"], f"leader lines {sid}: unknown government {gov}")
        need(len(lines) >= 30, f"leader lines {sid}: only {len(lines)} lines (spec 01 section 5.3: at least 30 per government)")
        for c in contexts:
            need(any(ln["context"] == c for ln in lines), f"leader lines {sid}: no {c} line")
        for b in ("hostile", "neutral", "warm"):
            need(any(ln.get("band") == b for ln in lines), f"leader lines {sid}: no {b} greeting")
        sources = {i["id"]: i["source"] for i in data["governments"].get(gov, {}).get("institutions", [])}
        anchor = f"basis-{gov}"
        mark = f'<a id="{anchor}"></a>'
        section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
        for ln in lines:
            insts = ln.get("institutions", [])
            want = sorted({f"{anchor} {sources[i]}" for i in insts if i in sources})
            for i in insts:
                need(i in sources, f"leader lines {sid}/{ln['id']}: {i} is not an institution of {gov}")
            need(sorted(ln.get("basis", [])) == want, f"leader lines {sid}/{ln['id']}: basis {ln.get('basis', [])} should be {want}")
            for one in ln.get("basis", []):
                label = one.split(" ")[1]
                need(section and f"\n- {label} " in section, f"leader lines {sid}/{ln['id']}: {anchor} lists no source {label}")


def war_checks(mod_dir, data, lang, need):
    """Government Phase 4: casus belli name goals that exist, goals name terms that exist (an available goal needs an
    available term), incident sources are incidents AiDiplomacy can raise, the goals Wars.java allows without a casus
    belli are available, white peace costs nothing, and every entry has a lang name and description."""
    ai = open(os.path.join(mod_dir, "src", "main", "java", "com", "aexm", "colonynations", "diplomacy", "AiDiplomacy.java"),
              encoding="utf-8").read()
    incidents = set(re.findall(r'new Incident\("([a-z_]+)"', ai))
    for cid, c in data["casus_belli"].items():
        for g in c["goals"]:
            need(g in data["war_goals"], f"casus belli {cid}: unknown war goal {g}")
        for src in c["sources"]:
            if src.startswith("incident:"):
                need(src[9:] in incidents, f"casus belli {cid}: {src[9:]} is not an incident AiDiplomacy raises")
    for gid, g in data["war_goals"].items():
        term = data["peace_terms"].get(g["term"])
        need(term is not None, f"war goal {gid}: unknown peace term {g['term']}")
        need(not g["available"] or (term is not None and term["available"]), f"war goal {gid}: available but its term is not")
    for gid in ("tribute", "humiliation"):
        need(data["war_goals"].get(gid, {}).get("available"), f"war goal {gid}: Wars.NO_CB_GOALS needs it available")
    # Government Phase 7 (design section 23.5): ransom and prisoner exchange are clauses of every peace, never a goal's term.
    for tid in ("ransom", "prisoner_exchange"):
        need(data["peace_terms"].get(tid, {}).get("clause"), f"peace term {tid}: must be a clause (Government Phase 7)")
    for gid, g in data["war_goals"].items():
        need(not data["peace_terms"].get(g["term"], {}).get("clause"), f"war goal {gid}: its term {g['term']} is a clause")
    need(data["peace_terms"].get("white_peace", {}).get("cost") == 0, "peace term white_peace: must exist and cost 0")
    for folder, key in (("casus_belli", "casus_belli"), ("war_goals", "war_goal"), ("peace_terms", "peace_term")):
        for eid in data[folder]:
            for k in (f"colonynations.{key}.{eid}", f"colonynations.{key}.{eid}.desc"):
                need(k in lang, f"{folder} {eid}: missing lang key {k}")


def gov_event_checks(mod_dir, data, lang, need):
    """Government Phase 6 part 2 (design section 22): 15+ events that can happen; an event naming governments cites a
    source of each one's Historical Basis section, an any-government event cites none (spec 00 Rule 1); the default
    choice is open to players and costs no Influence; references and lang keys exist."""
    basis_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    basis = open(basis_path, encoding="utf-8").read() if os.path.exists(basis_path) else ""
    events = data["government_events"]
    usable = [e for e in events.values() if e.get("available", True)]
    need(len(usable) >= 15, f"only {len(usable)} government events can happen (spec 01 deliverable 5: 15 or more)")
    outcomes = {k.rsplit(".", 1)[1] for k in lang if k.startswith("colonynations.succession_outcome.")}
    for eid, e in events.items():
        base = f"colonynations.gov_event.{eid}"
        for key in (".title", ".text", ".effects", ".when"):
            need(base + key in lang, f"government event {eid}: missing lang key {base}{key}")
        govs = e["governments"]
        for g in govs:
            need(g in data["governments"], f"government event {eid}: unknown government {g}")
        cites = e.get("basis", [])
        if not govs:
            need(not cites, f"government event {eid}: an any-government event makes no historical claim, so it cites nothing")
        else:
            need(base + ".note" in lang, f"government event {eid}: a historical event needs a note saying what the source documents")
            for g in govs:
                need(any(c.startswith(f"basis-{g} ") for c in cites), f"government event {eid}: cites no Historical Basis source for {g}")
        for one in cites:
            anchor, label = one.split(" ")
            mark = f'<a id="{anchor}"></a>'
            section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
            need(section, f"government event {eid}: Historical Basis anchor {anchor} not found")
            need(f"\n- {label} " in section, f"government event {eid}: {anchor} lists no source {label}")
            need(anchor[len("basis-"):] in govs, f"government event {eid}: cites {anchor}, a government it does not apply to")
        for pol in e.get("policies", []) + e.get("requires", []):
            need(pol in data["policies"], f"government event {eid}: unknown policy {pol}")
        ids = [c["id"] for c in e["choices"]]
        need(len(set(ids)) == len(ids), f"government event {eid}: duplicate choice ids")
        need(e["defaultChoice"] in ids, f"government event {eid}: default choice {e['defaultChoice']} is not a choice")
        need(any(not x.get("aiOnly") for x in e["choices"]), f"government event {eid}: no choice open to players")
        for c in e["choices"]:
            need(f"{base}.choice.{c['id']}" in lang and f"{base}.choice.{c['id']}.effects" in lang,
                 f"government event {eid}: missing lang for choice {c['id']}")
            if c["id"] == e["defaultChoice"]:
                need(not c.get("aiOnly"), f"government event {eid}: the default choice must be open to players")
                need(not any(x["type"] == "influence" and x["amount"] < 0 for x in c["effects"]),
                     f"government event {eid}: the default choice must cost no Influence")
            for x in c["effects"] + e.get("effects", []):
                if x["type"] == "repeal":
                    need(x["policy"] in data["policies"], f"government event {eid}: repeals unknown policy {x['policy']}")
                if x["type"] == "ruler":
                    need(c.get("aiOnly", False), f"government event {eid}/{c['id']}: only an AI choice may replace the ruler")
                    need(x["outcome"] in outcomes, f"government event {eid}: unknown succession outcome {x['outcome']}")
                if x["type"] == "council_rule":
                    need(govs == ["holy_lordship"], f"government event {eid}: council_rule is a Holy Lordship mode")
                if x["type"] == "drain":
                    need(govs == ["mining_free_town"], f"government event {eid}: drain is the Mining Free Town's ore depletion")
        for x in e.get("effects", []):
            need(x["type"] not in ("ruler", "repeal", "council_rule", "new_heir", "free_captives", "ransom", "skip_levy", "drain"),
                 f"government event {eid}: {x['type']} must be a choice")
        if e["trigger"] == "divine_low":
            need(govs == ["holy_lordship"], f"government event {eid}: divine_low is a Holy Lordship trigger")
        # Government Phase 7 (design section 23): captive events only where the model documents captives at work or
        # ransom, so no event invents a practice for a government (spec 00 Rule 1).
        labour = {g for g, d in data["governments"].items() if "captiveLabor" in d}
        effects = [x["type"] for x in e.get("effects", [])] + [x["type"] for c in e["choices"] for x in c["effects"]]
        if e["trigger"] == "captives" or "captives_flee" in effects:
            need(govs and set(govs) <= labour, f"government event {eid}: captives at work exist only for {sorted(labour)}")
        if e["trigger"] == "ransom" or "ransom" in effects:
            need(govs and all("ransom" in captive_exits(data["governments"][g]) for g in govs),
                 f"government event {eid}: ransom only for governments whose captives can be ransomed")
        # Government Phase 7 part 2 (design section 24.5): jizya and levy events only for governments whose data lists
        # the jizya or the devshirme (the Sultanate; spec 01 section 1.5: the jizya applies only to the Sultanate).
        def has_inst(g, inst):
            return any(i["id"] == inst for i in data["governments"][g].get("institutions", []))
        if e["trigger"] == "jizya" or "jizya" in effects:
            need(govs and all(has_inst(g, "jizya") for g in govs), f"government event {eid}: the jizya exists only for the Sultanate")
        if e["trigger"] == "levy_due" or "skip_levy" in effects:
            need(govs and all(has_inst(g, "devshirme") for g in govs), f"government event {eid}: the devshirme levy exists only for the Sultanate")


# Government Phase 7 part 3b (design section 26): the two content rules of spec 01 deliverable 9 that are about words
# and data. Spec 01 section 1.5 (Holy Lordship): "Any rite involving killing is codex-only (Rule 1)". The history notes
# (lang keys ending ".note", shown only on the Basis and Events pages as "History: ...") are this mod's codex; every
# other text is something a player sees an NPC say or do, a choice, a name or a description.
WORD = re.compile(r"[a-z]+")
# Historical Basis, Holy Lordship: "any rite involving killing or bloodletting ... is never performed by NPCs".
RITE_KILLING = {"sacrifice", "sacrifices", "sacrificed", "sacrificing", "sacrificial", "immolate", "immolated",
                "immolation", "immolating", "bloodletting", "bloodlet"}
KILLING = {"kill", "kills", "killed", "killing", "killings", "slay", "slays", "slain", "slew", "murder", "murders",
           "murdered", "execute", "executes", "executed", "execution", "executions", "behead", "beheads", "beheaded",
           "beheading", "slaughter", "slaughters", "slaughtered", "massacre", "massacres", "massacred", "strangle",
           "strangled", "fratricide"}
RITE = {"rite", "rites", "ritual", "rituals", "ceremony", "ceremonies", "ceremonial", "offering", "offerings", "altar",
        "altars", "sacred", "temple", "temples", "god", "gods", "goddess", "deity", "deities", "shrine", "shrines",
        "worship", "priest", "priests", "priestess", "festival", "festivals", "holy", "divine", "blessing", "appease"}
# Spec 01 section 1.5, captive labour limits: "Captives are never items or trade listings." Words for a person, matched
# as whole words of an id (split at _ / . :) or a name, never as parts of a longer word.
PERSON = {"slave", "slaves", "enslaved", "captive", "captives", "thrall", "thralls", "prisoner", "prisoners", "hostage",
          "hostages", "servant", "servants", "serf", "serfs", "villager", "villagers", "citizen", "citizens", "person",
          "persons", "people", "child", "children", "worker", "workers", "peasant", "peasants", "janissary",
          "janissaries", "recruit", "recruits", "human", "humans", "man", "men", "woman", "women", "boy", "boys", "girl",
          "girls", "body", "bodies", "corpse", "head", "heads", "skull", "skulls"}
ITEM_ID = re.compile(r"#?[a-z0-9_.-]+:[a-z0-9_/.-]+")


def killing_rite(words):
    """Why a text or a data document describes a rite involving killing, or None (design 26.1)."""
    words = set(words)
    if words & RITE_KILLING:
        return f"names a rite of killing ({', '.join(sorted(words & RITE_KILLING))})"
    if words & KILLING and words & RITE:
        return f"puts a killing ({', '.join(sorted(words & KILLING))}) next to a rite ({', '.join(sorted(words & RITE))})"
    return None


def person_item(item_id):
    """Why an item id is a person as an item, or None (design 26.2). A spawn egg is a creature as an item."""
    path = item_id.lstrip("#").split(":", 1)[-1]
    words = set(WORD.findall(path))
    if words & PERSON:
        return f"names a person ({', '.join(sorted(words & PERSON))})"
    if path.endswith("spawn_egg"):
        return "is a spawn egg"
    return None


def strings(x):
    """Every string in a JSON document, keys and values."""
    if isinstance(x, dict):
        for k, v in x.items():
            yield k
            yield from strings(v)
    elif isinstance(x, list):
        for v in x:
            yield from strings(v)
    elif isinstance(x, str):
        yield x


def content_rule_checks(data, lang, need):
    """Spec 01 deliverable 9: "No NPC performs a rite involving killing" and "No person appears as an item or trade
    listing" (design section 26)."""
    for key, text in lang.items():
        if key.endswith(".note"):
            continue  # the codex: history notes may describe what happened, with their sources
        why = killing_rite(WORD.findall(text.lower()))
        need(why is None, f"lang {key}: {why}; a rite involving killing is codex-only (spec 01 section 1.5, Rule 1)")
    for folder, docs in data.items():
        for did, doc in docs.items():
            ids = [did] + [s for s in strings(doc) if not s.startswith("colonynations.")]
            why = killing_rite(w for s in ids for w in WORD.findall(s.lower()))
            need(why is None, f"{folder} {did}: {why}; no NPC performs a rite involving killing (spec 01 deliverable 9)")
            for s in strings(doc):
                if ITEM_ID.fullmatch(s) and not s.startswith(("c:", "#c:", "incident:")):
                    why = person_item(s)
                    need(why is None, f"{folder} {did}: item {s} {why}; no person is an item (spec 01 section 1.5)")
    for gid, g in data["trade_goods"].items():
        words = set(WORD.findall(gid)) | set(WORD.findall(g.get("resource", "")))
        name = lang.get(f"colonynations.trade_good.{gid}", "")
        words |= set(WORD.findall(name.lower()))
        need(not words & PERSON, f"trade good {gid}: a trade listing names a person ({', '.join(sorted(words & PERSON))})")
        need(person_item(g["item"]) is None, f"trade good {gid}: item {g['item']} {person_item(g['item'])}")
    for folder in ("events", "government_events"):
        for eid, e in data[folder].items():
            effects = list(e.get("effects", [])) + [x for c in e.get("choices", []) for x in c.get("effects", [])]
            for x in effects:
                if x.get("type") in ("give", "receive"):
                    words = set(WORD.findall(str(x.get("resource", ""))))
                    need(not words & PERSON, f"{folder} {eid}: {x['type']} of {x.get('resource')}: people are never goods")


def content_rule_selftest():
    """The two rules above catch what they are for and let ordinary text through (run on every validation)."""
    caught = ["The priests sacrifice captives at the temple.", "Captives are killed at the altar.",
              "A ritual execution ends the festival.", "The lord's bloodletting opens the festival."]
    allowed = ["Killings and insults can be settled by payment instead of war.", "Killed one of their people",
               "People of %1$s are leaving small offerings.", "Enough blood. Let us talk of terms.",
               "3 citizen(s) lost, 2 raider(s) killed."]
    for t in caught:
        assert killing_rite(WORD.findall(t.lower())), f"self-test: not caught: {t}"
    for t in allowed:
        assert killing_rite(WORD.findall(t.lower())) is None, f"self-test: wrongly caught: {t}"
    for i in ("minecraft:villager_spawn_egg", "examplemod:captive", "examplemod:thrall_contract", "minecraft:pig_spawn_egg"):
        assert person_item(i), f"self-test: item not caught: {i}"
    for i in ("minecraft:wheat", "minecraft:manuscript_page", "minecraft:iron_ingot", "minecraft:mangrove_log"):
        assert person_item(i) is None, f"self-test: item wrongly caught: {i}"


QUOTE = re.compile(r'["\u201c\u2018]([^"\u201c\u201d\u2018\u2019]+)["\u201d\u2019]')
VERSE = re.compile(r"\b\d{1,3}:\d{1,3}\b")


def scripture_like(text):
    """Religion (design 11.3): a chapter-and-verse reference, or a quotation of more than 12 words. A heuristic: it cannot
    prove that a text quotes no scripture (R-R18); the codex is written as description, never as quotation."""
    if VERSE.search(text):
        return "a chapter-and-verse reference"
    for q in QUOTE.findall(text):
        if len(q.split()) > 12:
            return "a quotation of more than 12 words"
    return None


def economy_checks(mod_dir, data, lang, need):
    """Emerald Economy Phase 2a (spec 06; docs/economy/design.md 7.1, 8.1): every government has an exchange mode;
    every cited field names sources of Historical Basis section 19 (anchor basis-economy) that the government's own rows
    of that section cite, or says UNVERIFIED; the valuation table agrees with the trade goods' base prices and names a
    known reference item per resource; mode names and default price rules exist."""
    path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    text = open(path, encoding="utf-8").read()
    mark = '<a id="basis-economy"></a>'
    need(mark in text, "economy: Historical Basis section 19 (basis-economy) not found")
    section = text.split(mark, 1)[1].split("\n<a id=", 1)[0] if mark in text else ""
    sources = set(re.findall(r"^- (X\d+) ", section, re.M))
    for gov in data["governments"]:
        need(gov in data["exchange_modes"], f"exchange_modes: government {gov} has no mode")
    for gid, m in data["exchange_modes"].items():
        where = f"exchange_modes {gid}"
        need(gid in data["governments"], f"{where}: unknown government")
        need(f"colonynations.economy.mode.{m['mode']}" in lang, f"{where}: no lang name for mode {m['mode']}")
        rows = [ln for ln in section.split("\n") if ln.startswith(f"| {gid} |")]
        need(len(rows) >= 3, f"{where}: section 19 has {len(rows)} rows for it, expected 3 (mode, mint, practices)")
        cited = " ".join(rows)
        for field, b in m["basis"].items():
            if b == "UNVERIFIED":
                continue
            for one in b.split(" ")[1:]:
                if one.startswith("X"):
                    need(one in sources, f"{where} {field}: {one} is not in section 19's source list")
                need(re.search(rf"\b{one}\b", cited), f"{where} {field}: section 19's rows for {gid} do not cite {one}")
        if m["mode"] in ("coin",):
            need(all(v == 1 for v in m["coinShare"].values()), f"{where}: a coin mode runs fully in coin")
        if m["mode"] in ("barter", "rations", "redistribution"):
            need(all(v == 0 for v in m["coinShare"].values()), f"{where}: a {m['mode']} mode has no coin share")
        if m["mode"] == "mixed":
            shares = [m["coinShare"][t] for t in ("hamlet", "village", "town", "city")]
            need(shares == sorted(shares) and 0 < shares[0] and shares[-1] < 1, f"{where}: mixed shares must rise by tier inside (0, 1)")
        need(not m.get("localBarter") or m["mode"] == "rations", f"{where}: localBarter only with rations")
        need(not m["mint"] or m["mode"] in ("coin", "mixed"), f"{where}: a mint needs a coin or mixed mode")
    goods = {g["item"]: g["basePrice"] for g in data["trade_goods"].values()}
    for vid, v in data["valuations"].items():
        for item, price in v.get("items", {}).items():
            if item in goods:
                need(abs(goods[item] - price) < 1e-9, f"valuations {vid}: {item} is {price}, its trade good says {goods[item]}")
        need(v.get("items", {}).get("minecraft:emerald", 1.0) == 1.0, f"valuations {vid}: an emerald is worth 1")
        for res, item in v.get("resources", {}).items():
            need(item in v.get("items", {}) or item in goods, f"valuations {vid}: reference item {item} for {res} has no value")
    need("default" in data["valuations"], "valuations: no default.json")
    need("default" in data["price_rules"], "price_rules: no default.json")
    for rid, r in data["price_rules"].items():
        need(r.get("floor", 0.5) <= r.get("ceiling", 2.0), f"price_rules {rid}: floor above ceiling")


def religion_checks(mod_dir, data, lang, need):
    """Religion (spec 07; docs/religion/design.md sections 2.3 and 11.3): every basis names an anchor of Historical Basis
    section 20 and F ids that its own subsection cites and the source list holds; each government has exactly one state
    religion; missionary and apostle rows only for universalizing or mixed traditions and only for their own governments;
    lang names; no scripture-like text in the religion lang values."""
    path = os.path.join(mod_dir, "docs", "religion", "historical-basis.md")
    basis = open(path, encoding="utf-8").read() if os.path.exists(path) else ""
    need(basis, "religion: docs/religion/historical-basis.md missing")
    sources = set(re.findall(r"^- (F\d+) ", basis, re.M))

    def cites(where, one):
        parts = one.split(" ")
        anchor, ids = parts[0], parts[1:]
        mark = f'<a id="{anchor}"></a>'
        need(mark in basis, f"{where}: Historical Basis anchor {anchor} not found")
        section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in basis else ""
        for f in ids:
            need(f in sources, f"{where}: {f} is not in section 20's source list")
            need(re.search(rf"\b{f}\b", section), f"{where}: {anchor} does not cite {f}")

    owner = {}
    for tid, t in data["traditions"].items():
        where = f"tradition {tid}"
        need(t["basis"] == f"basis-religion-{tid}", f"{where}: basis must be basis-religion-{tid}")
        need(f'<a id="basis-religion-{tid}"></a>' in basis, f"{where}: no subsection in Historical Basis section 20")
        for gov, b in t["governments"].items():
            need(gov in data["governments"], f"{where}: unknown government {gov}")
            need(gov not in owner, f"{where}: government {gov} already has the state religion {owner.get(gov)}")
            owner[gov] = tid
            cites(f"{where} government {gov}", b)
        spreads = t["type"] in ("universalizing", "mixed")
        for group in ("missionary", "apostle"):
            for gov, role in t[group].items():
                need(spreads, f"{where}: {group} row for an ethnic tradition (design 2.3 rule 2)")
                need(gov in t["governments"], f"{where}: {group} row for {gov}, which does not follow it")
        for group in ("clergy", "missionary", "apostle"):
            for gov, role in t[group].items():
                # Clergy may also carry variants that are not government ids (senior, female, shrine: design 4.2).
                ok = gov == "default" or gov in t["governments"] or (group == "clergy" and gov not in data["governments"])
                need(ok, f"{where}: {group} row for {gov}, which does not follow it")
                need(role["title"] in lang, f"{where}: no lang text for {role['title']}")
                cites(f"{where} {group} {gov}", role["basis"])
        # Phase 5a part 2 (design 8.3): holy war only for a government that follows the tradition, with a cited basis.
        for gov, row in t.get("holyWar", {}).items():
            need(spreads, f"{where}: holyWar row for an ethnic tradition")
            need(gov in t["governments"], f"{where}: holyWar row for {gov}, which does not follow it")
            need(row.get("needs") in (None, "spiritual_seat"), f"{where}: holyWar {gov}: unknown condition {row.get('needs')}")
            cites(f"{where} holyWar {gov}", row["basis"])
        # Phase 5a part 4 (design 23): rites the clergy officiate in Colony Relations, each with a cited basis; an
        # exception names a government that follows the tradition, with its own basis.
        for rite, row in t.get("rites", {}).items():
            need(rite in ("wedding", "funeral"), f"{where}: unknown rite {rite}")
            cites(f"{where} rite {rite}", row["basis"])
            for gov, b in row.get("except", {}).items():
                need(gov in t["governments"], f"{where}: rite {rite} exception for {gov}, which does not follow it")
                cites(f"{where} rite {rite} except {gov}", b)
        for other in t["compatibility"]:
            need(other in data["traditions"] and other != tid, f"{where}: compatibility with unknown tradition {other}")
        for key in (t["name"], t["generic"], t["codex"], f"colonynations.religion.type.{t['type']}"):
            need(key in lang, f"{where}: no lang text for {key}")
    for gov in data["governments"]:
        need(gov in owner, f"government {gov}: no state religion (design 2.2)")
    # Phase 2b customs (design 5.3, 15): a known tradition, Rule 9 (a benefit and a cost), one schedule kind, a cited
    # basis of that tradition's subsection, lang name and description.
    for cid, c in data.get("customs", {}).items():
        where = f"custom {cid}"
        need(c["tradition"] in data["traditions"], f"{where}: unknown tradition {c['tradition']}")
        need(c["benefits"] and c["costs"], f"{where}: Rule 9 needs at least one benefit and one cost")
        kinds = [k for k in ("every", "times", "daily") if k in c["schedule"]]
        need(len(kinds) == 1, f"{where}: schedule needs exactly one of every, times, daily")
        need("times" not in c["schedule"] or "days" in c["schedule"], f"{where}: a 'times' schedule needs 'days'")
        need(c["basis"].split(" ")[0] == f"basis-religion-{c['tradition']}", f"{where}: basis must cite its tradition's subsection")
        cites(where, c["basis"])
        for key in (c["name"], c["desc"]):
            need(key in lang, f"{where}: no lang text for {key}")
        need(c["hours"] == 0 or "pause" in c["costs"], f"{where}: attendance hours without a pause cost")
    for key, text in lang.items():
        if key.startswith(("colonynations.religion.", "colonynations.codex.religion.")):
            bad = scripture_like(text)
            need(not bad, f"lang {key}: {bad} (design 11.3: describe, never quote scripture)")


def capital_checks(mod_dir, data, lang, need):
    """Capitals (spec 08; docs/capitals/design.md 4.4): every government has a capital-loss band whose basis names an
    anchor of Historical Basis section 21 (docs/capitals/historical-basis.md) or of the government's own section, and
    source ids that this anchor's section cites and the source list holds; lang for every band and history cause."""
    path = os.path.join(mod_dir, "docs", "capitals", "historical-basis.md")
    basis = open(path, encoding="utf-8").read() if os.path.exists(path) else ""
    need(basis, "capitals: docs/capitals/historical-basis.md missing")
    gov_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    gov_basis = open(gov_path, encoding="utf-8").read() if os.path.exists(gov_path) else ""
    sources = set(re.findall(r"^- (C\d+) ", basis, re.M))
    for gid, g in data["governments"].items():
        loss = g.get("capitalLoss")
        need(loss is not None, f"government {gid}: no capitalLoss band (Capitals, Historical Basis 21.14)")
        if not loss:
            continue
        need(f"colonynations.capital.band.{loss['band']}" in lang, f"government {gid}: no lang for band {loss['band']}")
        parts = loss["basis"].split(" ")
        anchor, ids = parts[0], parts[1:]
        if anchor.startswith("basis-capitals"):
            mark = f'<a id="{anchor}"></a>'
            need(mark in basis, f"government {gid}: capitalLoss anchor {anchor} not in docs/capitals/historical-basis.md")
            section = basis.split(mark, 1)[1].split('<a id="basis-', 1)[0].split("\n## Sources", 1)[0] if mark in basis else ""
            for c in ids:
                need(c in sources, f"government {gid}: capitalLoss cites {c}, not in section 21's source list")
                need(re.search(rf"\b{c}\b", section), f"government {gid}: {anchor} does not cite {c}")
            # The 21.14 table row of this government names the same band.
            row = [ln for ln in section.splitlines() if ln.startswith(f"| {gid} |")]
            need(row and f"| {loss['band']} |" in row[0], f"government {gid}: band {loss['band']} differs from its 21.14 row")
        else:
            need(anchor == g.get("basis"), f"government {gid}: capitalLoss cites {anchor}, not its own section or section 21")
            mark = f'<a id="{anchor}"></a>'
            section = gov_basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in gov_basis else ""
            for sid in ids:
                need(f"\n- {sid} " in section, f"government {gid}: capitalLoss cites {sid}, not a source of {anchor}")
    for cause in ("founded", "selected", "captured", "destroyed", "abandoned", "left", "transferred", "admin"):
        need(f"colonynations.capital.cause.{cause}" in lang, f"capitals: no lang for history cause {cause}")


def core_checks(mod_dir, data, lang, need):
    """Capitals Phase 5 (docs/capitals/design.md 7.2, 7.3, 10.1): every government has 5-7 unlocks of known core buildings,
    one of each; each unlock cites sources that exist (section 21's source list or the government's own section); no
    UNVERIFIED unlock (the schema admits only supported, partial, corrected); every building has an effect and a cost
    (Rule 9); lang for names, notes and effects; goal fits name known goals."""
    path = os.path.join(mod_dir, "docs", "capitals", "historical-basis.md")
    basis = open(path, encoding="utf-8").read() if os.path.exists(path) else ""
    sources = set(re.findall(r"^- (C\d+) ", basis, re.M))
    gov_path = os.path.join(mod_dir, "docs", "government", "historical-basis.md")
    gov_basis = open(gov_path, encoding="utf-8").read() if os.path.exists(gov_path) else ""
    for bid, b in data["core_buildings"].items():
        need(b["effects"] and b["upkeep"] > 0 and b["fee"] > 0, f"core_buildings {bid}: an effect without a cost or a cost without an effect (Rule 9)")
        need(f"colonynations.core.{bid}" in lang, f"core_buildings {bid}: no lang name")
        for g in b["fits"]:
            need(g in data["goals"], f"core_buildings {bid}: fit for unknown goal {g}")
        for e in b["effects"]:
            need(f"colonynations.core.effect.{e['key']}" in lang, f"core_buildings {bid}: no lang for effect {e['key']}")
    for gid in data["governments"]:
        need(gid in data["core_unlocks"], f"government {gid}: no core_unlocks file")
    for gid, u in data["core_unlocks"].items():
        need(gid in data["governments"], f"core_unlocks {gid}: unknown government")
        seen = [e["building"] for e in u["unlocks"]]
        need(len(seen) == len(set(seen)), f"core_unlocks {gid}: a building twice")
        for e in u["unlocks"]:
            need(e["building"] in data["core_buildings"], f"core_unlocks {gid}: unknown building {e['building']}")
            need(e["name"] in lang and e["note"] in lang, f"core_unlocks {gid}/{e['building']}: no lang for name or note")
            for one in e["basis"]:
                anchor, label = one.split(" ")
                if anchor == "basis-capitals":
                    need(label in sources, f"core_unlocks {gid}/{e['building']}: cites {label}, not in section 21's source list")
                else:
                    need(anchor == f"basis-{gid}", f"core_unlocks {gid}/{e['building']}: cites {anchor}, another government's section")
                    mark = f'<a id="{anchor}"></a>'
                    section = gov_basis.split(mark, 1)[1].split('<a id="basis-', 1)[0] if mark in gov_basis else ""
                    need(f"\n- {label} " in section, f"core_unlocks {gid}/{e['building']}: {anchor} lists no source {label}")
            for k in e.get("drop", []):
                need(any(x["key"] == k for x in data["core_buildings"].get(e["building"], {}).get("effects", [])),
                     f"core_unlocks {gid}/{e['building']}: drops unknown effect {k}")


def scripture_selftest():
    assert scripture_like("see John 3:16") is not None
    assert scripture_like('he said "one two three four five six seven eight nine ten eleven twelve thirteen"') is not None
    assert scripture_like('the "Opet festival" at Thebes, 1215 and 1419-21') is None


def main(mod_dir):
    content_rule_selftest()
    scripture_selftest()
    res = os.path.join(mod_dir, "src", "main", "resources")
    data_dir = os.path.join(res, "data", "colonynations", "colonynations")
    lang = load(os.path.join(res, "assets", "colonynations", "lang", "en_us.json"))
    errors = []
    data = {}
    for folder, schema_name in FOLDERS.items():
        schema = load(os.path.join(mod_dir, "schemas", schema_name + ".schema.json"))
        data[folder] = {}
        for path in sorted(glob.glob(os.path.join(data_dir, folder, "*.json"))):
            doc = load(path)
            try:
                jsonschema.validate(doc, schema)
            except jsonschema.ValidationError as e:
                errors.append(f"{path}: {e.message}")
            data[folder][os.path.basename(path)[:-5]] = doc

    def need(cond, msg):
        if not cond:
            errors.append(msg)

    for cid, c in data["cultures"].items():
        need(c["names"] in data["name_lists"], f"culture {cid}: unknown name list {c['names']}")
        for g in c["governments"]:
            need(g in data["governments"], f"culture {cid}: unknown government {g}")
        for p in c["personalities"]:
            need(p in data["personalities"], f"culture {cid}: unknown personality {p}")
        need(f"colonynations.culture.{cid}" in lang, f"culture {cid}: no lang name")
        for st in STANDINGS:
            n = sum(1 for k in lang if k.startswith(f"colonynations.dialogue.{cid}.{st}."))
            need(n >= 20, f"culture {cid}: only {n} dialogue lines for {st} (spec: at least 20)")
    for pid, p in data["personalities"].items():
        for other in p.get("likes", []) + p.get("dislikes", []):
            need(other in data["personalities"], f"personality {pid}: unknown personality {other}")
    government_checks(mod_dir, data, lang, need)
    codex_checks(mod_dir, data, lang, need)
    role_checks(data, lang, need)
    goal_checks(mod_dir, data, lang, need)
    policy_checks(mod_dir, data, lang, need)
    leader_line_checks(mod_dir, data, lang, need)
    war_checks(mod_dir, data, lang, need)
    gov_event_checks(mod_dir, data, lang, need)
    territory_checks(mod_dir, data, lang, need)
    power_checks(data, lang, need)
    overhaul_checks(data, lang, need)
    tier_checks(data, lang, need)
    governor_checks(mod_dir, data, lang, need)
    decree_checks(mod_dir, data, lang, need)
    grievance_checks(mod_dir, data, lang, need)
    agenda_checks(mod_dir, data, lang, need)
    minor_faction_checks(data, lang, need)
    crisis_checks(data, lang, need)
    capture_checks(data, lang, need)
    strategy_checks(mod_dir, data, lang, need)
    outpost_checks(data, lang, need)
    wall_style_checks(mod_dir, data, lang, need)
    outpost_form_checks(mod_dir, data, lang, need)
    economy_checks(mod_dir, data, lang, need)
    religion_checks(mod_dir, data, lang, need)
    capital_checks(mod_dir, data, lang, need)
    core_checks(mod_dir, data, lang, need)
    content_rule_checks(data, lang, need)
    for tid, t in data["treaties"].items():
        for other in t.get("includes", []) + t.get("requiresTreaties", []):
            need(other in data["treaties"], f"treaty {tid}: unknown treaty {other}")
        need(f"colonynations.treaty.{tid}" in lang, f"treaty {tid}: no lang name")
        # Balance of Power Phase 3c (docs/power/design.md section 14): treaties of submission.
        tribute_fields = ("tributeShare", "tributeMax", "lordValue", "payerValue", "bandwagonValue", "revoltRatio", "maxPerLord")
        if t.get("subordinate"):
            need(t.get("tributeShare", 0) > 0 and t.get("tributeMax", 0) > 0,
                 f"treaty {tid}: a subordinate treaty needs tributeShare and tributeMax above 0")
        else:
            need(not any(k in t for k in tribute_fields), f"treaty {tid}: tribute fields on a treaty that is not subordinate")
        need(t.get("proposable", True) or t.get("subordinate", False), f"treaty {tid}: only a subordinate treaty may be unproposable")
    if "vassal_treaty" in data["peace_terms"]:
        need(data["treaties"].get("vassal_treaty", {}).get("subordinate", False),
             "peace term vassal_treaty needs the subordinate treaty vassal_treaty (Balance of Power Phase 3c)")
    for pid, p in data["projects"].items():
        if "requiresTreaty" in p:
            need(p["requiresTreaty"] in data["treaties"], f"project {pid}: unknown treaty {p['requiresTreaty']}")
        need(f"colonynations.project.{pid}" in lang, f"project {pid}: no lang name")
    for tid, t in data["settlement_templates"].items():
        for b in t["buildings"]:
            need(b["type"] in data["building_profiles"], f"template {tid}: unknown building {b['type']}")
        need(any(b["type"] == "townhall" for b in t["buildings"]), f"template {tid}: no town hall")
    for nid, n in data["name_lists"].items():
        for form in n["nationForms"]:
            need(form in lang, f"name list {nid}: missing lang key {form}")
    if len(data["events"]) < 12:
        errors.append(f"only {len(data['events'])} events (spec: at least 12)")
    for eid, e in data["events"].items():
        ids = [c["id"] for c in e["choices"]]
        need(e["defaultChoice"] in ids, f"event {eid}: default choice {e['defaultChoice']} is not a choice")
        for c in e["choices"]:
            if c["id"] == e["defaultChoice"]:
                gives = [x for x in c["effects"] if x["type"] in ("give", "project_extra")]
                need(not gives, f"event {eid}: the default choice {c['id']} must not take anything from the player")
        for key in (f"colonynations.event.{eid}.title", f"colonynations.event.{eid}.text"):
            need(key in lang, f"event {eid}: missing lang key {key}")
        for c in e["choices"]:
            need(f"colonynations.event.{eid}.choice.{c['id']}" in lang, f"event {eid}: missing lang for choice {c['id']}")
            for eff in c["effects"]:
                need(eff["type"] in EFFECT_TYPES, f"event {eid}/{c['id']}: unknown effect type {eff['type']}")
                if "reason" in eff:
                    need(eff["reason"] in lang, f"event {eid}/{c['id']}: missing lang key {eff['reason']}")
    if len(data["encounters"]) < 12:
        errors.append(f"only {len(data['encounters'])} conversations (want at least 12)")
    for eid, e in data["encounters"].items():
        for o in e["options"]:
            need(f"colonynations.encounter.{eid}.option.{o['id']}" in lang, f"encounter {eid}: missing lang for option {o['id']}")
        for cid, c in data["cultures"].items():
            need(f"colonynations.encounter.{eid}.{cid}.text" in lang, f"encounter {eid}: missing text for culture {cid}")
            ds = [delta(c.get("virtues", {}), o["virtues"]) for o in e["options"]]
            need(max(ds) >= 2, f"encounter {eid}: {cid} likes no answer {ds}")
            need(min(ds) <= -2, f"encounter {eid}: {cid} dislikes no answer {ds}")
    for cid in data["cultures"]:
        for outcome in ("good", "neutral", "bad"):
            need(f"colonynations.reaction.{cid}.{outcome}.1" in lang, f"culture {cid}: no {outcome} reaction lines")
        need(f"colonynations.talk.bye.{cid}" in lang, f"culture {cid}: no farewell line")
    for key, text in lang.items():
        for ph in re.findall(r"%[^%\s]*?[a-zA-Z]", text):
            need(re.fullmatch(r"%\d+\$s", ph) is not None, f"lang {key}: placeholder {ph} (use %N$s)")

    counts = ", ".join(f"{k}={len(v)}" for k, v in data.items())
    if errors:
        print(f"{len(errors)} problem(s):")
        for e in errors:
            print("  " + e)
        return 1
    print(f"data ok: {counts}, lang keys={len(lang)}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "."))
