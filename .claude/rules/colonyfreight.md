---
paths:
  - "mods-src/colonyfreight/**"
  - ".github/workflows/colonyfreight.yml"
  - ".github/workflows/colonyfreight-bench.yml"
---

# Colony Freight (`colonyfreight`) notes, as of 2026-12-06

- Spec: `docs/specs/MineColonies_Logistics_Redesign_Subagent_Prompt.md` (Scott's upload, 2026-12-05), Phase 0 plus
  roadmap phases 1 to 6. The spec has no Phase 7.
- Source: `mods-src/colonyfreight`, 0.6.0-phase6 on `main` (PRs #12 to #18 merged; #18, the Dispatcher fix, merged
  by Scott 2026-12-07 as 57b79d6). PR #100 (branch `claude/project-thread-7dtlq4`, 0.6.1-tickbudget) spreads a
  Dispatcher pass over ticks within the 1 ms budget (R4, D33). Researched
  against MineColonies 1.1.1420. Zero Mixins.
- Scott's answers (`docs/09`): Q1 the Dispatcher is a seat; Q2 the Dispatch Center is a tab inside the Warehouse
  window; Q4 player rules may override Critical; Q5 Claude decides blueprints (generator script); Q6 keep the name;
  Q7 research pack animals/carts (result: no cart mod in the pack, would need a courier AI patch, not built);
  Q8 Courier Lodge dropped.
- Verified MineColonies facts: a courier picks from the Warehouse queue only when its own queue is empty; there are
  no request-system events (poll instead). Carry limit is 2^(L-1)+1 stacks (the wiki is wrong). A courier inactive
  for 600 updates fails its queued tasks.
- Companion links: NeoForge IMC methods `freight_dock` (sent to colonytrade/colonynations), `route_cost`,
  `crew_affinity`, `planned_demand` (accepted). The companions have no IMC code yet (D21).
- Benchmark and Dispatcher status:
  - Target (lead time at least 30% lower than vanilla) was MISSED. Results are noisy: same code and seed gave a
    vanilla normal-load mean of 248.6 / 277.4 / 353.4 s in three runs, so compare averaged repeats (`[bench-xN]`).
  - 3x run 47595006568: normal load 268.4 vs 265.8 s (-1.0%, ranges overlap), builder orders +31.2%; heavy load
    5.4% more orders done, builder -57.3%, p90 +22.5%. Slowest Colony Freight tick up to 40.8 ms (next fix: split the
    Dispatcher pass across ticks).
  - PR #18 adds `assignment.fillAhead` (default false) and raises waveStacks 8 -> 16.
  - Scott was told not to seat a Dispatcher in his world until the fix lands. It landed (PR #18) but is not installed:
    the PC still has the pre-fix 0.6.0-phase6 jar.
- Harness facts: a colony needs a packet-dropping ServerPlayer as important player (QuietPlayer) and force-loaded
  chunks to stay ACTIVE. MineColonies disease hits colonies bigger than the initial size, so the harness cures every
  20 ticks. Couriers sleep at night, so scenarios start at dawn. Idle couriers self-pick Warehouse tasks
  (bypassing reservations).
- `tools/check_data.py` checks JSON and translation keys; `tools/blueprints/gen_blueprints.py . --check` checks
  the generated blueprints match the generator. Edit the generator, not the blueprints.
- On the PC: 0.6.0-phase6 installed 2026-12-05 evening, Scott's local time (2026-12-06 UTC), at his request (jar from `main` run 47585802392, commit 59318bb);
  backup `colonyfreight-install-20261205-1800` (mods, config, saves). Not played yet. That is the AExM instance, which
  Scott asked on 2026-12-08 to leave alone.
- MineColonies Addons Test instance: 0.6.1-tickbudget (PR #100, run 47892892716) installed 2026-12-08 14:17 Denver;
  backup `backups\MineColonies Addons Test\colonyfreight-install-20261208-1417` (CurseForge backups folder).
- Days follow the sun since 0.6.2 (PR #163, D34): `dispatch/FreightClock`; durations stay in game ticks.
