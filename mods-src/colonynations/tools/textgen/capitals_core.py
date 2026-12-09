"""Capitals (spec 08) Phase 5 part 1: the 15 core buildings and the unlocks per government (docs/capitals/design.md
7.1-7.4, 10.1). Imported by capitals.py. The numbers are game balance (design 7.3); the unlocks are Historical Basis
section 21 (D-C13), copied row by row and checked against it below, so a change there fails the build here.
"""
import os
import re

# Design 7.3: slots W(L) = 1, 1, 2, 2, 3; s = assigned / W(L); k = L x s; effect = rate x k; upkeep u x L; fee f x L.
SLOTS = [1, 1, 2, 2, 3]

# effect entries: (key, rate, cap, flag) ; flag "floor" = floor(rate x k), an int "from" = rate once k >= from
CORE = {
    "grand_market": dict(name="Grand Market", jobs=["merchant"], ministry="steward", pillar="economics", latent=True, power=2,
                         upkeep=0.2, fee=15, fits={"maritime_commerce": 0.5, "civic_prestige": 0.5},
                         effects=[("trade", 0.05, 0.25, None), ("priceDrift", 0.08, 0, None), ("traderVisits", 0.1, 0, None)],
                         desc="Trade income +5% per strength (at most 25%), slower price drift, more foreign trader visits"),
    "treasury_mint": dict(name="Treasury and Mint", jobs=["minter"], ministry="steward", pillar="economics", latent=False, power=2,
                          upkeep=0.2, fee=15, fits={"mineral_wealth": 1, "civic_prestige": 0.5}, module="economy",
                          effects=[("mintCap", 0.4, 0, None), ("upkeepCut", 0.02, 0, None)],
                          desc="Mint cap +0.4 emeralds a day per strength; the capital's upkeep -2% per strength"),
    "merchant_harbor": dict(name="Merchant Harbor", jobs=["harbourmaster", "sailor"], ministry="steward", pillar="economics", latent=True,
                            power=1.5, upkeep=0.25, fee=15, fits={"maritime_commerce": 1},
                            effects=[("seaTrade", 0.1, 0, None), ("caravanCapacity", 0.5, 0, "floor"), ("tradingPost", 1, 0, 3)],
                            desc="Sea trade routes +10% per strength, one more caravan per two levels, a trading-post treaty from level 3"),
    "royal_storehouse": dict(name="Royal Storehouse Complex", jobs=["storekeeper"], ministry="steward", pillar="economics", latent=True,
                             power=1.5, upkeep=0.15, fee=12, fits={"provisioning_and_infrastructure": 1, "self_sufficient_seclusion": 0.5},
                             effects=[("famineReserve", 20, 0, None), ("stockoutCut", 0.1, 0, None)],
                             desc="A famine reserve of 20 food-days per strength; fewer stockouts"),
    "relay_hub": dict(name="Caravan and Relay Hub", jobs=["runner", "caravaneer"], ministry="envoy", pillar="diplomacy", latent=True,
                      power=1.5, upkeep=0.15, fee=12, fits={"provisioning_and_infrastructure": 1, "territorial_expansion": 0.5},
                      effects=[("caravanSpeed", 0.05, 0, None), ("envoyHaste", 0.1, 0, None), ("interception", 0.1, 0, None)],
                      desc="Envoys from the capital travel 10% fewer days per strength; faster, safer caravans"),
    "arsenal": dict(name="Arsenal and Shipyard", jobs=["shipwright", "armourer"], ministry="marshal", pillar="military", latent=False,
                    power=2.5, upkeep=0.3, fee=18, fits={"raiding_and_tribute": 1, "hegemony": 0.5, "territorial_expansion": 0.5},
                    effects=[("warStrength", 0.03, 0, None), ("naval", 1, 0, 2)],
                    desc="War strength +3% per strength; naval reach from level 2 where the model had a shipyard"),
    "great_mine": dict(name="Great Mine and Smelting Works", jobs=["miner", "smelter"], ministry="works", pillar="economics", latent=False,
                       power=2, upkeep=0.25, fee=18, fits={"mineral_wealth": 1}, choices=["ore", "stone"],
                       effects=[("out", 4, 0, None)],
                       desc="One chosen resource (ore or stone): +4 units a day per strength in the capital"),
    "agricultural_works": dict(name="Agricultural Works", jobs=["farmer", "herder"], ministry="works", pillar="economics", latent=True,
                               power=1.5, upkeep=0.15, fee=12, fits={"self_sufficient_seclusion": 1, "provisioning_and_infrastructure": 0.5},
                               choices=["food"], effects=[("out", 6, 0, None)],
                               desc="One crop or herd: +6 food a day per strength in the capital"),
    "craft_quarter": dict(name="Master Craft Quarter", jobs=["master_artisan"], ministry="works", pillar="economics", latent=False,
                          power=1.5, upkeep=0.2, fee=15, fits={"civic_prestige": 0.5, "self_sufficient_seclusion": 0.5},
                          choices=["goods", "luxury"], effects=[("out", 3, 0, None)],
                          desc="One product line (goods or luxuries): +3 units a day per strength in the capital"),
    "garrison": dict(name="Garrison Fortress", jobs=["drillmaster"], ministry="marshal", pillar="military", latent=False, power=3,
                     upkeep=0.3, fee=18, fits={"homeland_defense": 1, "hegemony": 0.5, "territorial_expansion": 0.5},
                     effects=[("warStrength", 0.04, 0, None), ("defense", 1, 0, None), ("garrisonTraining", 0.1, 0, None)],
                     desc="War strength +4% and the capital's defence +1 per strength"),
    "great_temple": dict(name="Great Temple", jobs=["clergy"], ministry="spiritual", pillar="diplomacy", latent=True, power=1,
                         upkeep=0.2, fee=15, fits={"faith_propagation": 1, "monumental_legacy": 0.5}, module="religion",
                         effects=[("legitimacy", 0.4, 0, None), ("pilgrimage", 1, 0, 1)],
                         desc="Legitimacy target +0.4 per strength; a pilgrimage destination"),
    "monastery_school": dict(name="Monastery and School", jobs=["teacher"], ministry="spiritual", pillar="diplomacy", latent=True, power=1,
                             upkeep=0.15, fee=12, fits={"faith_propagation": 0.5, "civic_prestige": 0.5},
                             effects=[("council", 0.02, 0.1, None)],
                             desc="Every council seat's effectiveness +0.02 per strength (at most 0.1)"),
    "ritual_site": dict(name="Ritual Site", jobs=["keeper"], ministry="spiritual", pillar="diplomacy", latent=True, power=1,
                        upkeep=0.1, fee=10, fits={"faith_propagation": 0.5, "monumental_legacy": 0.5},
                        effects=[("stability", 0.5, 0, None), ("legitimacy", 0.3, 0, None)],
                        desc="Stability target +0.5 and Legitimacy target +0.3 per strength"),
    "monument": dict(name="Monument Complex", jobs=["mason"], ministry="works", pillar="diplomacy", latent=True, power=1.5,
                     upkeep=0.1, fee=45, fits={"monumental_legacy": 1, "civic_prestige": 0.5},
                     effects=[("legitimacy", 0.6, 0, None), ("influence", 0.05, 0, None)],
                     desc="Legitimacy target +0.6 and Influence +0.05 a day per strength"),
    "observatory": dict(name="Observatory and Academy", jobs=["astronomer"], ministry="spiritual", pillar="economics", latent=True, power=1,
                        upkeep=0.15, fee=12, fits={"civic_prestige": 0.5, "self_sufficient_seclusion": 0.5},
                        effects=[("farmOut", 0.02, 0, None), ("council", 0.01, 0, None)],
                        desc="The capital's food output +2% per strength (the calendar); council seats +0.01 per strength"),
}

# Effects a government's corrected form does not give (design 7.2: no state shipyard was found).
DROP = {("jarldom", "arsenal"): ["naval"], ("military_order_state", "arsenal"): ["naval"]}

EFFECT_NAMES = {
    "trade": "Trade income", "priceDrift": "Price drift cut", "traderVisits": "Foreign trader visits a day", "mintCap": "Mint cap a day",
    "upkeepCut": "Capital upkeep cut", "seaTrade": "Sea trade value", "caravanCapacity": "Extra caravans", "tradingPost": "Trading-post treaty",
    "famineReserve": "Famine reserve (food-days)", "stockoutCut": "Stockout cut", "caravanSpeed": "Caravan speed",
    "envoyHaste": "Envoy travel time cut", "interception": "Interception cut", "warStrength": "War strength", "naval": "Naval reach",
    "out": "Output a day", "defense": "Capital defence", "garrisonTraining": "Garrison training", "legitimacy": "Legitimacy target",
    "pilgrimage": "Pilgrimage destination", "council": "Council effectiveness", "stability": "Stability target", "influence": "Influence a day",
    "farmOut": "Capital food output",
}

UNLOCKS = {
    "monarchy": [
        ("grand_market", "supported", "C13"),
        ("treasury_mint", "supported", "C1, C4, C7, C8"),
        ("craft_quarter", "supported", "C14, C15"),
        ("garrison", "supported", "C10, C9, basis-monarchy S3"),
        ("great_temple", "supported", "C11, C2"),
        ("monastery_school", "supported", "C11, C12"),
    ],
    "jarldom": [
        ("merchant_harbor", "supported", "C62, C65, C66"),
        ("arsenal", "corrected", "C68, C54, C69, basis-jarldom S2"),
        ("garrison", "partial", "C56, C66, basis-jarldom S3"),
        ("ritual_site", "supported", "C59, C58, C60"),
        ("grand_market", "partial", "C63, C64, C66, C73"),
        ("monument", "supported", "C71, C72, C56"),
    ],
    "shogunate": [
        ("craft_quarter", "supported", "C188, C189"),
        ("agricultural_works", "supported", "C187"),
        ("garrison", "supported", "C164, C193, C194, C195"),
        ("great_temple", "supported", "C179, C180, C181, C182, C172"),
        ("monastery_school", "supported", "C183, C184, C179"),
        ("treasury_mint", "supported", "C173, C174"),
        ("observatory", "supported", "C185, C186"),
    ],
    "pharaonic_throne": [
        ("royal_storehouse", "supported", "basis-pharaonic_throne S1, C137, C142, C146"),
        ("agricultural_works", "supported", "C137"),
        ("monument", "supported", "C139, C138, basis-pharaonic_throne S1"),
        ("great_temple", "supported", "C139, C138, C140"),
        ("craft_quarter", "supported", "C140, C146"),
        ("ritual_site", "partial", "C145"),
    ],
    "sapa_empire": [
        ("royal_storehouse", "supported", "basis-sapa_empire S1, C197, C198, C199, C200"),
        ("relay_hub", "supported", "basis-sapa_empire S1, C201, C202, C203"),
        ("agricultural_works", "supported", "C204, C205, C207"),
        ("great_temple", "supported", "C210, C211, C212"),
        ("great_mine", "supported", "C206, C207, C208, C209"),
        ("ritual_site", "supported", "C221, C199"),
        ("craft_quarter", "supported", "C219, C216, C199, C218"),
    ],
    "polis": [
        ("grand_market", "supported", "C132, C115"),
        ("treasury_mint", "supported", "C127, C126, C133, C115, basis-polis S7"),
        ("great_mine", "supported", "basis-polis S7, C114, C127"),
        ("arsenal", "supported", "basis-polis S7, C121, C122, C123, C125"),
        ("great_temple", "supported", "C126, C131"),
        ("merchant_harbor", "supported", "C132, C122"),
    ],
    "merchant_republic": [
        ("grand_market", "supported", "C101, C102"),
        ("merchant_harbor", "supported", "basis-merchant_republic S5, C99"),
        ("arsenal", "supported", "C97, C98, C99, basis-merchant_republic S4"),
        ("treasury_mint", "supported", "C100"),
        ("great_temple", "corrected", "C108, C109, C110"),
        ("royal_storehouse", "supported", "C101"),
        ("craft_quarter", "supported", "C107, C106"),
    ],
    "clan_chiefdom": [
        ("agricultural_works", "supported", "basis-clan_chiefdom S4, C79, C80, C83"),
        ("garrison", "partial", "C81, C82, C83"),
        ("craft_quarter", "partial", "C83, C92, C93"),
        ("monastery_school", "supported", "C88, C89, C90"),
        ("ritual_site", "supported", "C74, C76, C77, C78"),
    ],
    "holy_lordship": [
        ("monument", "supported", "C234, C235, basis-holy_lordship S1, S5"),
        ("great_temple", "supported", "C222, C235"),
        ("ritual_site", "supported", "C237, C221, C222"),
        ("agricultural_works", "supported", "C243, C244, C235"),
        ("grand_market", "supported", "C230, C231, C232, C233"),
        ("observatory", "partial", "C238, C239, C240, C241, C242, C236"),
    ],
    "ecclesiastical_principality": [
        ("great_temple", "supported", "C21"),
        ("monastery_school", "supported", "C25"),
        ("royal_storehouse", "corrected", "C23, C26, C27"),
        ("grand_market", "supported", "C21, basis-ecclesiastical_principality S1"),
        ("treasury_mint", "supported", "C22, C23, C28"),
    ],
    "mining_free_town": [
        ("great_mine", "supported", "C33, C34, C36, C39, basis-mining_free_town S1"),
        ("treasury_mint", "supported", "C32, C35, C37"),
        ("grand_market", "partial", "C36, C34"),
        ("great_temple", "supported", "C34, C33"),
        ("monument", "supported", "C34, C36"),
    ],
    "military_order_state": [
        ("garrison", "supported", "C41, C40, C42, basis-military_order_state S1"),
        ("arsenal", "corrected", "C41, C40, C42, C45, C46, C43, C47"),
        ("great_temple", "supported", "C41, C40"),
        ("craft_quarter", "partial", "C42"),
        ("royal_storehouse", "supported", "C42"),
    ],
    "sultanate": [
        ("garrison", "supported", "C156, basis-sultanate S3, C157"),
        ("grand_market", "supported", "C154"),
        ("treasury_mint", "supported", "C149, C162, basis-sultanate S7"),
        ("great_temple", "supported", "C158, C151"),
        ("arsenal", "supported", "C155"),
        ("observatory", "partial", "C161, C158"),
    ],
}

NAMES = {"Grand Market": "grand_market", "Treasury and Mint": "treasury_mint", "Merchant Harbor": "merchant_harbor",
         "Royal Storehouse Complex": "royal_storehouse", "Caravan and Relay Hub": "relay_hub", "Arsenal and Shipyard": "arsenal",
         "Great Mine and Smelting Works": "great_mine", "Agricultural Works": "agricultural_works",
         "Agricultural Works (herds)": "agricultural_works", "Master Craft Quarter": "craft_quarter", "Garrison Fortress": "garrison",
         "Great Temple": "great_temple", "Monastery and School": "monastery_school", "Ritual Site": "ritual_site",
         "Monument Complex": "monument", "Observatory and Academy": "observatory"}
STATUSES = ("supported", "partial", "corrected")
_DOCS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "docs")


def hb_rows():
    """Every row of every government's core-building table in Historical Basis section 21: gov -> building -> cells."""
    with open(os.path.join(_DOCS, "capitals", "historical-basis.md"), encoding="utf-8") as f:
        hb = f.read()
    rows = {}
    parts = re.split(r'<a id="basis-capitals-([a-z_]+)"></a>', hb)
    for i in range(1, len(parts), 2):
        m = re.search(r"\*\*Core-building unlocks[^\n]*\n(.*?)\n\n\*\*", parts[i + 1], re.S)
        if not m:
            continue
        table = rows.setdefault(parts[i], {})
        for line in m.group(1).split("\n"):
            cells = [c.strip() for c in line.split("|")[1:-1]]
            if line.startswith("| ") and len(cells) >= 4 and cells[0] in NAMES:
                table[NAMES[cells[0]]] = cells
    return hb, rows


def basis(gov, cites):
    """'C13, basis-monarchy S3' -> ['basis-capitals C13', 'basis-monarchy S3']; a bare 'S5' belongs to the last basis-<gov>."""
    out, last = [], None
    for c in [c.strip() for c in cites.split(",")]:
        if c.startswith("basis-"):
            last = c.split(" ")[0]
            out.append(c)
        elif c.startswith("S"):
            out.append(f"{last} {c}")
        else:
            out.append(f"basis-capitals {c}")
    return out


def check():
    """Rule 1 and design 10.1: each unlock is its government's HB row (same sources, a kept verdict), every source exists,
    nothing UNVERIFIED-only, DROPPED or REPLACED is unlocked, 5 to 7 unlocks per government, one of each type."""
    hb, rows = hb_rows()
    with open(os.path.join(_DOCS, "government", "historical-basis.md"), encoding="utf-8") as f:
        gov_hb = f.read()
    for gov, entries in UNLOCKS.items():
        assert 5 <= len(entries) <= 7, (gov, len(entries))
        assert len({b for b, _, _ in entries}) == len(entries), gov
        for b, status, cites in entries:
            assert b in CORE and status in STATUSES, (gov, b, status)
            cells = rows.get(gov, {}).get(b)
            assert cells, f"{gov}/{b}: no row in HB 21"
            verdict = cells[1]
            assert "DROPPED" not in verdict and "REPLACED**" not in verdict, (gov, b, verdict)
            assert not verdict.startswith("`UNVERIFIED"), (gov, b, verdict)
            assert cells[3] == cites, f"{gov}/{b}: sources {cites!r} differ from HB {cells[3]!r}"
            for one in basis(gov, cites):
                anchor, label = one.split(" ")
                if anchor == "basis-capitals":
                    assert f"\n- {label} (" in hb, f"{gov}/{b}: no source {label} in HB 21"
                else:
                    mark = f'<a id="{anchor}"></a>'
                    assert mark in gov_hb, f"{gov}/{b}: no anchor {anchor}"
                    section = gov_hb.split(mark, 1)[1].split('<a id="basis-', 1)[0]
                    assert f"\n- {label} " in section, f"{gov}/{b}: {anchor} lists no {label}"
        for b, cells in rows.get(gov, {}).items():
            kept = "DROPPED" not in cells[1] and "REPLACED**" not in cells[1]
            assert kept == any(e[0] == b for e in entries), f"{gov}/{b}: HB verdict {cells[1]!r} and the unlocks disagree"
    for b, d in CORE.items():
        # Rule 9 (design 12): every building has an effect and a cost
        assert d["effects"] and d["upkeep"] > 0 and d["fee"] > 0 and d["power"] > 0, b
    return rows


def note(cells):
    """The codex note: what the sources document, the HB's own 'culture name and form' cell without markup."""
    return re.sub(r"\*\*|`", "", cells[2])


# Phase 5 part 2 (capitals design 7.1, 15.14): the 15 core buildings as huts for players. Per building: the centre item of
# its recipe (XTX / XBX / XXX with structurize:sceptergold and planks, as the capital huts; vanilla items that no
# MineColonies hut recipe (DefaultRecipeProvider, 1.1.1420) and no other Colony Nations hut uses) and the MineColonies hut
# model it borrows (models/block/<name>.json exists in MineColonies 1.1.1420). Game choices, no historical claim.
HUTS = {
    "grand_market": ("minecraft:emerald_block", "blockhutdeliveryman"),
    "treasury_mint": ("minecraft:gold_block", "blockhutblacksmith"),
    "merchant_harbor": ("minecraft:oak_boat", "blockhutfisherman"),
    "royal_storehouse": ("minecraft:hay_block", "blockhutwarehouse"),
    "relay_hub": ("minecraft:saddle", "blockhutcowboy"),
    "arsenal": ("minecraft:anvil", "blockhutsawmill"),
    "great_mine": ("minecraft:blast_furnace", "blockhutsmeltery"),
    "agricultural_works": ("minecraft:iron_hoe", "blockhutfarmer"),
    "craft_quarter": ("minecraft:smithing_table", "blockhutstonemason"),
    "garrison": ("minecraft:shield", "blockhutbarracks"),
    "great_temple": ("minecraft:bell", "blockhutmysticalsite"),
    "monastery_school": ("minecraft:bookshelf", "blockhutschool"),
    "ritual_site": ("minecraft:campfire", "blockhuttavern"),
    "monument": ("minecraft:chiseled_stone_bricks", "blockhutguardtower"),
    "observatory": ("minecraft:spyglass", "blockhutuniversity"),
}

# Job display names (MineColonies builds the key "com.<ns>.job.<path>", JobEntry.java:128). The clergy are Religion's.
JOB_NAMES = {
    "merchant": "Merchant", "minter": "Minter", "harbourmaster": "Harbourmaster", "sailor": "Sailor",
    "storekeeper": "Storekeeper", "runner": "Runner", "caravaneer": "Caravaneer", "shipwright": "Shipwright",
    "armourer": "Armourer", "miner": "Miner", "smelter": "Smelter", "farmer": "Farmer", "herder": "Herder",
    "master_artisan": "Master Artisan", "drillmaster": "Drillmaster", "teacher": "Teacher", "keeper": "Keeper",
    "mason": "Mason", "astronomer": "Astronomer",
}


# MineColonies 1.1.1420 hut models that use "map/map_icons" (gone from vanilla 1.21.1) as a transparent texture "transp"
# (models/block/<name>.json at tag v1.21.1-1.1.1420); our models of them point "transp" at our own empty texture, so
# the game logs no missing texture and draws nothing there.
MAP_ICONS_PARENTS = {"blockhutbeekeeper", "blockhutcombatacademy", "blockhutdyer", "blockhutfletcher", "blockhutuniversity"}
TRANSPARENT = {"transp": "colonynations:block/transparent"}


def block(b):
    return "blockhut" + b.replace("_", "")


def job_id(job):
    return "core_" + job.replace(" ", "_").lower()


def write_huts(res, lang, write_json):
    """Hut block assets, recipe, loot table and names for the 15 core huts (the capital huts' shapes)."""
    assert set(HUTS) == set(CORE), "every core building needs a hut row"
    for b, (centre, model) in HUTS.items():
        bl = block(b)
        write_json(os.path.join(res, "assets", "colonynations", "blockstates", bl + ".json"), {"variants": {
            f"facing={f}": {"model": f"colonynations:block/{bl}", "y": y}
            for f, y in (("east", 0), ("south", 90), ("west", 180), ("north", 270))}})
        block_model = {"parent": f"minecolonies:block/{model}", "render_type": "minecraft:cutout"}
        item_model = {"parent": f"minecolonies:item/{model}"}
        if model in MAP_ICONS_PARENTS:
            block_model["textures"] = dict(TRANSPARENT)
            item_model["textures"] = dict(TRANSPARENT)
        write_json(os.path.join(res, "assets", "colonynations", "models", "block", bl + ".json"), block_model)
        write_json(os.path.join(res, "assets", "colonynations", "models", "item", bl + ".json"), item_model)
        write_json(os.path.join(res, "data", "colonynations", "recipe", bl + ".json"), {
            "type": "minecraft:crafting_shaped", "category": "misc",
            "key": {"B": {"item": centre}, "T": {"item": "structurize:sceptergold"}, "X": {"tag": "minecraft:planks"}},
            "pattern": ["XTX", "XBX", "XXX"], "result": {"count": 1, "id": f"colonynations:{bl}"}})
        write_json(os.path.join(res, "data", "colonynations", "loot_table", "blocks", bl + ".json"), {
            "type": "minecraft:block", "pools": [{"bonus_rolls": 0.0, "conditions": [{"condition": "minecraft:survives_explosion"}],
                                                  "entries": [{"type": "minecraft:item", "functions": [
                                                      {"function": "minecraft:copy_name", "source": "block_entity"}],
                                                      "name": f"colonynations:{bl}"}], "rolls": 1.0}],
            "random_sequence": f"colonynations:blocks/{bl}"})
        name = CORE[b]["name"]
        lang[f"block.colonynations.{bl}"] = name
        lang[f"block.minecolonies.{bl}"] = name
        lang[f"com.colonynations.building.cn_{b}"] = name
        lang[f"com.colonynations.building.cn_{b}.desc"] = CORE[b]["desc"] + " Only in your capital, one of each, in a free core building slot."
        for job in CORE[b]["jobs"]:
            if job != "clergy":
                lang[f"com.colonynations.job.{job_id(job)}"] = JOB_NAMES[job]



def write(data, lang, write_json):
    rows = check()
    for b, d in CORE.items():
        body = {"category": d["pillar"], "jobs": d["jobs"], "slots": SLOTS, "fee": d["fee"], "upkeep": d["upkeep"],
                "pillar": d["pillar"], "latent": d["latent"], "power": d["power"], "ministry": d["ministry"], "fits": d["fits"],
                "effects": [dict(key=k, rate=r, **({"cap": c} if c else {}), **({"floor": True} if f == "floor" else {}),
                                 **({"from": f} if isinstance(f, int) else {})) for k, r, c, f in d["effects"]]}
        if d.get("choices"):
            body["choices"] = d["choices"]
        if d.get("module"):
            body["module"] = d["module"]
        write_json(os.path.join(data, "core_buildings", b + ".json"), body)
        lang[f"colonynations.core.{b}"] = d["name"]
        lang[f"colonynations.core.{b}.desc"] = d["desc"]
    for gov, entries in UNLOCKS.items():
        out = []
        for b, status, cites in entries:
            e = {"building": b, "status": status, "basis": basis(gov, cites), "name": f"colonynations.core.{b}",
                 "note": f"colonynations.core.{b}.{gov}.note"}
            if DROP.get((gov, b)):
                e["drop"] = DROP[(gov, b)]
            out.append(e)
            lang[f"colonynations.core.{b}.{gov}.note"] = note(rows[gov][b])
        write_json(os.path.join(data, "core_unlocks", gov + ".json"), {"unlocks": out})
    for k, text in EFFECT_NAMES.items():
        lang[f"colonynations.core.effect.{k}"] = text
    write_huts(os.path.normpath(os.path.join(data, "..", "..", "..")), lang, write_json)
    lang.update(LANG)


LANG = {
    "colonynations.core.check.ok": "This core building can be built.",
    "colonynations.core.check.not_capital": "Core buildings stand only in your faction's capital (a full settlement, not an outpost).",
    "colonynations.core.check.locked": "Your government does not unlock this core building.",
    "colonynations.core.check.built": "Your capital already has this core building; it can have one of each.",
    "colonynations.core.check.no_slot": "All core building slots are full: demolish one first.",
    "colonynations.core.check.cooldown": "The free slot is still cooling down after a demolition.",
    "colonynations.core.check.funds": "Not enough emeralds for the fee.",
    "colonynations.core.check.module": "This core building needs a module that is switched off on this server.",
    "colonynations.core.check.disabled": "Core buildings are turned off in this server's settings.",
    "colonynations.core.upgrade_refused": "This core building can't be upgraded: %1$s",
    "colonynations.core.fee_owed": "%1$s reached level %2$s: a fee of %3$s emeralds is owed (Treasury page of the Government bookmark).",
    "colonynations.core.demolished": "%1$s is gone: its slot opens again on day %2$s, and %3$s emeralds are owed for the replacement.",
    "colonynations.core.removed_unbuilt": "%1$s was removed before it was built: its slot is free again.",
    "colonynations.core.info.header": "Core buildings of %1$s: %2$s of %3$s slots used",
    "colonynations.core.info.row": "%1$s (slot %2$s): level %3$s, strength %4$s%5$s",
    "colonynations.core.info.held": ", held from another faction",
    "colonynations.core.info.disabled": ", disabled (not usable by its holder)",
    "colonynations.core.info.idle": ", idle (no longer in the capital)",
    "colonynations.core.info.unpaid": ", unpaid or unstaffed today",
    "colonynations.core.info.built": " (built)",
    "colonynations.core.info.score": "  %1$s: score %2$s%3$s",
    "colonynations.core.info.cooldown": "Slot %1$s free again on day %2$s",
    "colonynations.core.info.none": "No core buildings yet",
    "colonynations.core.info.unlocks": "Unlocked by %1$s: %2$s",
    # Phase 5 part 3 (design 9.2, 15.15): the capital page of the Faction panel and the huts' Core Buildings tab.
    "colonynations.core.view.tab": "Core Buildings",
    "colonynations.core.view.open": "Core",
    "colonynations.core.view.hut_open": "Open in the Faction panel",
    "colonynations.core.view.header": "Core buildings in %1$s: %2$s of %3$s slots used",
    "colonynations.core.view.no_capital": "This faction has no capital, so it has no core building slots.",
    "colonynations.core.view.no_faction": "This colony belongs to no faction yet.",
    "colonynations.core.view.no_government": "Adopt a government to unlock core buildings.",
    "colonynations.core.view.slot_built": "Slot %1$s: %2$s, level %3$s. Staff %4$s of %5$s, strength %6$s, upkeep %7$s emeralds a day",
    "colonynations.core.view.slot_unbuilt": "Slot %1$s: %2$s, placed, waiting for the builder (level 0)",
    "colonynations.core.view.slot_free": "Slot %1$s: free. Place one of the core huts unlocked below in your capital.",
    "colonynations.core.view.slot_cooling": "Slot %1$s: shut after a demolition until day %2$s",
    "colonynations.core.view.effects": "  Now: %1$s",
    "colonynations.core.view.effects_none": "  Gives nothing today (not built, unstaffed, unpaid or not in use).",
    "colonynations.core.view.output": "%1$s a day",
    "colonynations.core.view.others_header": "Core buildings outside the capital's slots",
    "colonynations.core.view.other": "%1$s in %2$s, level %3$s%4$s",
    "colonynations.core.view.unlocks_header": "Unlocked by %1$s (%2$s)",
    "colonynations.core.view.none_unlocked": "This government unlocks no core buildings.",
    "colonynations.core.view.unlock": "%1$s: %2$s",
    "colonynations.core.view.unlock_cost": "  Fee %1$s emeralds a level (level 1 now %2$s), upkeep %3$s emeralds a level a day. %4$s",
    "colonynations.core.view.unlock_note": "  In history: %1$s (%2$s)",
    "colonynations.core.view.status.supported": "supported by the sources",
    "colonynations.core.view.status.partial": "partly supported by the sources",
    "colonynations.core.view.status.corrected": "a form the sources support in place of the spec's",
    "colonynations.core.view.demolish": "Demolish",
    "colonynations.core.view.demolish_ask": "Demolish %1$s? Its levels are lost, %2$s emeralds are owed and slot %3$s stays shut until day %4$s. The hut block comes back as an item.",
    "colonynations.core.view.demolish_ask_unbuilt": "Remove %1$s? It was never built, so its slot is free again at once and nothing is owed.",
    "colonynations.core.view.confirm": "Confirm",
    "colonynations.core.view.keep": "Keep %1$s",
    "colonynations.core.view.cancel": "Cancel",
    "colonynations.core.demolish.asked": "Press Confirm to demolish %1$s.",
    "colonynations.core.demolish.not_asked": "Press Demolish first, then Confirm.",
    "colonynations.core.demolish.cancelled": "Nothing was demolished.",
    "colonynations.core.demolish.done": "%1$s was demolished.",
    "colonynations.core.demolish.reason": "it was demolished from the capital page",
    "colonynations.core.demolish.disabled": "Core buildings are turned off in this server's settings.",
    "colonynations.core.demolish.not_own": "Only a player faction's own core buildings can be demolished here.",
    "colonynations.core.demolish.not_sovereign": "Only your faction's Sovereign can demolish a core building.",
    "colonynations.core.demolish.empty": "That slot is empty now.",
    "colonynations.core.demolish.changed": "That slot holds another building now: look at the page again before demolishing.",
}
