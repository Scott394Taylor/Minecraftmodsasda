"""Compares the vanilla and dispatch benchmark reports (run/benchmark/bench-<mode>-<load>.json) as a Markdown table.

When a mode and load ran more than once ("[bench-xN]"), each number in the table is the mean over those runs, and the
mean lead time of every run is listed, because MineColonies' AI is not deterministic: the same seeded workload with
the same code gave vanilla mean lead times from 248.6 s to 353.4 s in three runs.

Usage: python3 -I tools/bench_compare.py <folder searched recursively for bench-*.json>
"""
import json
import math
import pathlib
import sys

# Lead times only cover completed orders, so a run that completes few of them says little.
MIN_COMPLETED_SHARE = 95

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
    ("Sick citizens cured by the harness", "sicknessCured", ""),
    ("Server tick, mean", "tickMeanMs", "ms"),
    ("Server tick, 99th percentile", "tickP99Ms", "ms"),
    ("Colony Freight time per tick, mean", "colonyFreightMeanMsPerTick", "ms"),
    ("Colony Freight slowest tick", "colonyFreightMaxMs", "ms"),
    ("Colony Freight ticks over its budget", "colonyFreightTicksOverBudget", ""),
    ("Colony Freight per busy tick, median", "cfVisitP50Ms", "ms"),
    ("Colony Freight per busy tick, 99th percentile", "cfVisitP99Ms", "ms"),
    ("Colony Freight slowest tick after warm-up", "cfVisitMaxAfterWarmupMs", "ms"),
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


def mean(values):
    vals = [v for v in values if num(v)]
    if not vals:
        return None
    m = sum(vals) / len(vals)
    return round(m) if all(isinstance(v, int) for v in vals) and len(vals) == 1 else round(m, 3)


def merge(runs):
    """One report whose numbers are the mean over the runs (None when there are no runs)."""
    if not runs:
        return None
    merged = dict(runs[0])
    for _, key, _ in ROWS:
        merged[key] = mean([r.get(key) for r in runs])
    for key in ("requestsCreated", "requestsCompleted"):
        merged[key] = mean([r.get(key) for r in runs])
    return merged


def share(report):
    return report["requestsCompleted"] / report["requestsCreated"] * 100 if report.get("requestsCreated") else 0.0


def table(van_runs, dis_runs):
    van, dis = merge(van_runs), merge(dis_runs)
    any_report = dis or van
    runs = max(len(van_runs), len(dis_runs))
    print(f"{any_report['days']} in-game days, seed {any_report['seed']}, "
          f"{any_report.get('ordersPerHutPerDay', '?')} orders per consumer hut per day, {any_report['citizens']} citizens, "
          f"{any_report['couriers']} couriers, Warehouse level {any_report['warehouseLevel']}, "
          f"{any_report['consumerHuts']} consumer huts.")
    if runs > 1:
        print(f"Runs: vanilla {len(van_runs)}, dispatch {len(dis_runs)}. Each number is the mean over the runs.")
    print()
    print("| Measure | Vanilla (addon off) | Dispatch | Change |")
    print("| --- | --- | --- | --- |")
    for label, key, unit in ROWS:
        a = van.get(key) if van else None
        b = dis.get(key) if dis else None
        change = ""
        if num(a) and num(b) and a != 0:
            change = f"{(b - a) / a * 100:+.1f}%"
        print(f"| {label} | {fmt(a, unit)} | {fmt(b, unit)} | {change} |")
    if runs > 1:
        for name, rs in (("vanilla", van_runs), ("dispatch", dis_runs)):
            leads = [r.get("leadMeanSeconds") for r in rs if num(r.get("leadMeanSeconds"))]
            if leads:
                print(f"\nMean lead time of each {name} run: {', '.join(fmt(v, 's') for v in leads)} "
                      f"(range {fmt(min(leads), 's')} to {fmt(max(leads), 's')}).", end="")
        print()
    if van and dis and num(van.get("leadMeanSeconds")) and num(dis.get("leadMeanSeconds")) and van["leadMeanSeconds"] > 0:
        cut = (van["leadMeanSeconds"] - dis["leadMeanSeconds"]) / van["leadMeanSeconds"] * 100
        shares = [min(share(r) for r in van_runs), min(share(r) for r in dis_runs)]
        direction = f"{cut:.1f}% lower" if cut >= 0 else f"{-cut:.1f}% higher"
        print(f"\nMean lead time is {direction} in dispatch mode "
              f"(({van['leadMeanSeconds']} - {dis['leadMeanSeconds']}) / {van['leadMeanSeconds']}). "
              f"Orders completed{' (lowest run)' if runs > 1 else ''}: vanilla {shares[0]:.1f}%, dispatch {shares[1]:.1f}%.")
        if min(shares) < MIN_COMPLETED_SHARE:
            print(f"\n**No verdict**: lead time only counts completed orders, and fewer than {MIN_COMPLETED_SHARE}% "
                  f"completed in at least one run, so the comparison is not valid.")
        else:
            verdict = "met" if cut >= 30 else "missed"
            print(f"Target of at least 30% lower: **{verdict}**.")
            if runs == 1:
                print("This is one run per mode. Runs of the same code differ by 20% or more, so repeat it "
                      "(\"[bench-x3]\") before relying on it.")
            else:
                v_leads = [r["leadMeanSeconds"] for r in van_runs if num(r.get("leadMeanSeconds"))]
                d_leads = [r["leadMeanSeconds"] for r in dis_runs if num(r.get("leadMeanSeconds"))]
                if v_leads and d_leads and max(d_leads) < min(v_leads):
                    print("Every dispatch run had a lower mean lead time than every vanilla run.")
                elif v_leads and d_leads and min(d_leads) > max(v_leads):
                    print("Every dispatch run had a higher mean lead time than every vanilla run.")
                else:
                    print("The ranges of the two modes overlap, so the difference is within run-to-run variation.")
    if dis:
        print(f"\nDispatcher: {dis.get('dispatcher')}")


def main():
    root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    reports = {}
    for p in sorted(root.rglob("bench-*.json")):
        data = json.loads(p.read_text(encoding="utf-8"))
        # A "busy tick" is a tick in which Colony Freight did work for the colony (colonyFreightProfile, R4).
        prof = data.get("colonyFreightProfile") or {}
        if prof.get("visits"):
            data["cfVisitP50Ms"] = prof.get("p50Ms")
            data["cfVisitP99Ms"] = prof.get("p99Ms")
            data["cfVisitMaxAfterWarmupMs"] = prof.get("maxAfterWarmupMs")
        reports.setdefault((data.get("load", "heavy"), data.get("mode", p.stem)), []).append(data)
    print("## Colony Freight benchmark\n")
    if not reports:
        print("No benchmark report was produced. Check the run logs.")
        return
    for load in sorted({k[0] for k in reports}, key=lambda x: (x != "normal", x)):
        print(f"### {load.capitalize()} load\n")
        table(reports.get((load, "vanilla"), []), reports.get((load, "dispatch"), []))
        print()


if __name__ == "__main__":
    main()
