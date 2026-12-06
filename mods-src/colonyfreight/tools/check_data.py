"""Checks Colony Freight's data files without Minecraft.

1. Every JSON file under src/main/resources parses.
2. Priority rule files only use known classes; zone category files only use known zones.
3. Every "colonyfreight.*" translation key written literally in Java exists in en_us.json,
   and every key built from an enum ("colonyfreight.class." + ..., kind., reason.) exists for all values.

Usage: python3 -I tools/check_data.py <mod dir>
"""
import json
import pathlib
import re
import sys

CLASSES = ["critical", "high", "normal", "low"]
KINDS = ["delivery", "pickup", "replenishment", "put_away", "transfer", "consolidation", "cycle_count", "freight", "player_order"]
REASONS = ["rule_hut", "rule_item", "rule_building", "raid_guard", "starving", "healer", "player_action",
           "default_building", "pickup", "routine", "restock", "restock_urgent", "put_away", "dock_full"]
MODES = ["dispatch", "vanilla", "disabled_server"]
SPECS = ["generalist", "runner", "hauler", "collector", "stocker", "depot_keeper"]
COURIER_STATES = ["working", "resting", "asleep"]
ZONES = ["bulk", "pick", "tools", "food", "intermediates", "overflow"]
ADVICE = ["overflow", "slot_a", "misplaced", "dead_stock"]
DEPOT_STATES = ["stocked", "in_transit", "wait_stock", "order"]
# Keys MineColonies builds from our registry names (block item name, BuildingEntry#getTranslationKey + ".desc").
KPIS = ["lead_mean", "lead_p90", "on_time", "backlog", "utilization", "distance_per_stack", "stockouts", "fill", "discrepancies"]
FILTERS = ["all", "critical", "high", "normal", "low", "deliveries", "pickups"]
ACTIONS = [f"{a}.{r}" for a in ("pin", "cancel", "reassign") for r in ("ok", "gone", "started", "no_courier", "not_active")]
FIXED_KEYS = ["block.colonyfreight.blockhutdepot", "com.colonyfreight.building.depot", "com.colonyfreight.building.depot.desc",
              "block.colonyfreight.blockhutfreightdock", "com.colonyfreight.building.freightdock", "com.colonyfreight.building.freightdock.desc"]


def main(root: pathlib.Path) -> int:
    errors = []
    res = root / "src/main/resources"
    for f in res.rglob("*.json"):
        try:
            json.loads(f.read_text(encoding="utf-8"))
        except ValueError as e:
            errors.append(f"{f}: {e}")
    for f in (res / "data").rglob("priority_rules/*.json"):
        data = json.loads(f.read_text(encoding="utf-8"))
        for building, cls in data.get("buildings", {}).items():
            if cls.lower() not in CLASSES:
                errors.append(f"{f}: unknown class {cls!r} for {building}")
    for f in (res / "data").rglob("zone_categories/*.json"):
        data = json.loads(f.read_text(encoding="utf-8"))
        if str(data.get("zone", "")).lower() not in ZONES:
            errors.append(f"{f}: unknown zone {data.get('zone')!r}")
    lang = json.loads((res / "assets/colonyfreight/lang/en_us.json").read_text(encoding="utf-8"))
    used = set()
    for f in (root / "src/main/java").rglob("*.java"):
        used.update(re.findall(r'"(colonyfreight\.[a-z0-9_.]+[a-z0-9_])"', f.read_text(encoding="utf-8")))
    for prefix, values in (("class", CLASSES), ("kind", KINDS), ("reason", REASONS), ("mode", MODES), ("spec", SPECS), ("courier_state", COURIER_STATES),
                             ("zone", ZONES), ("advice", ADVICE), ("depot.state", DEPOT_STATES),
                             ("kpi", KPIS), ("gui.filter", FILTERS), ("gui.action", ACTIONS)):
        used.update(f"colonyfreight.{prefix}.{v}" for v in values)
    used.update(FIXED_KEYS)
    for key in sorted(used):
        if key not in lang:
            errors.append(f"missing translation key {key}")
    for e in errors:
        print("ERROR", e)
    print(f"checked {len(used)} keys, {len(errors)} problem(s)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")))
