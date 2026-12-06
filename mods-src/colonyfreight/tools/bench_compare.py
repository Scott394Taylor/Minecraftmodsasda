"""Compares the vanilla and dispatch benchmark reports (run/benchmark/bench-<mode>.json) as a Markdown table.

Usage: python3 -I tools/bench_compare.py <folder searched recursively for bench-*.json>
"""
import json
import math
import pathlib
import sys

ROWS = [
    ("Requests created", "requestsCreated", ""),
    ("Requests completed", "requestsCompleted", ""),
    ("Still open at the end", "requestsOpenAtEnd", ""),
    ("Failed or cancelled", "requestsFailedOrCancelled", ""),
    ("Mean lead time", "leadMeanSeconds", "s"),
    ("Median lead time", "leadMedianSeconds", "s"),
    ("90th percentile lead time", "leadP90Seconds", "s"),
    ("Builder order mean lead time", "builderLeadMeanSeconds", "s"),
    ("Stacks delivered", "stacksDelivered", ""),
    ("Courier distance", "courierDistanceBlocks", "blocks"),
    ("Distance per stack", "distancePerStack", "blocks"),
    ("Requests that reached the player (stockouts)", "stockoutRequests", ""),
    ("Server tick, mean", "tickMeanMs", "ms"),
    ("Server tick, 99th percentile", "tickP99Ms", "ms"),
    ("Colony Freight time per tick, mean", "colonyFreightMeanMsPerTick", "ms"),
    ("Colony Freight slowest tick", "colonyFreightMaxMs", "ms"),
    ("Colony Freight ticks over its budget", "colonyFreightTicksOverBudget", ""),
    ("Server ticks measured", "serverTicks", ""),
    ("Wall-clock time", "wallSeconds", "s"),
]


def num(v):
    return isinstance(v, (int, float)) and not (isinstance(v, float) and math.isnan(v))


def fmt(v, unit):
    if not num(v):
        return "n/a"
    text = f"{v:,}" if isinstance(v, int) else f"{v:,.3f}".rstrip("0").rstrip(".")
    return f"{text} {unit}".strip()


def main():
    root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    reports = {}
    for p in sorted(root.rglob("bench-*.json")):
        data = json.loads(p.read_text(encoding="utf-8"))
        reports[data.get("mode", p.stem)] = data
    print("## Colony Freight benchmark\n")
    if not reports:
        print("No benchmark report was produced. Check the run logs.")
        return
    van, dis = reports.get("vanilla"), reports.get("dispatch")
    any_report = dis or van
    print(f"{any_report['days']} in-game days, seed {any_report['seed']}, {any_report['citizens']} citizens, "
          f"{any_report['couriers']} couriers, Warehouse level {any_report['warehouseLevel']}, "
          f"{any_report['consumerHuts']} consumer huts.\n")
    print("| Measure | Vanilla (addon off) | Dispatch | Change |")
    print("| --- | --- | --- | --- |")
    for label, key, unit in ROWS:
        a = van.get(key) if van else None
        b = dis.get(key) if dis else None
        change = ""
        if num(a) and num(b) and a != 0:
            change = f"{(b - a) / a * 100:+.1f}%"
        print(f"| {label} | {fmt(a, unit)} | {fmt(b, unit)} | {change} |")
    if van and dis and num(van.get("leadMeanSeconds")) and num(dis.get("leadMeanSeconds")) and van["leadMeanSeconds"] > 0:
        cut = (van["leadMeanSeconds"] - dis["leadMeanSeconds"]) / van["leadMeanSeconds"] * 100
        verdict = "met" if cut >= 30 else "missed"
        print(f"\nMean lead time is {cut:.1f}% lower in dispatch mode "
              f"(({van['leadMeanSeconds']} - {dis['leadMeanSeconds']}) / {van['leadMeanSeconds']}). "
              f"Target of at least 30% lower: **{verdict}**.")
    if dis:
        print(f"\nDispatcher: {dis.get('dispatcher')}")


if __name__ == "__main__":
    main()
