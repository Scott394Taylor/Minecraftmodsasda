# Factions (spec 02): design

This covers what is built: Phase 1, the faction model and membership (sections 1 to 10), Phase 2, the Faction
panel (section 11), Phase 3, the faction network (section 12), Phase 4, faction goals (section 13), and Phase 5,
content, balance and the soak test, with the architecture overview, package map and compatibility notes (section 14).
Spec: [`docs/specs/factions/02_Factions_and_Faction_Panel_Prompt.md`](../../../../docs/specs/factions/02_Factions_and_Faction_Panel_Prompt.md)
(sections 1.1 to 1.3, "Public API", "Open decisions"), with the capital order from spec 08 section 1.3.
Code ground truth: [ground-truth.md](ground-truth.md). Open items: [risks-and-questions.md](risks-and-questions.md).

## 1. A faction is a `Nation`

Spec 00 renames "nation" to "faction". The Java class keeps its name (`nation/Nation.java`), so saves, the public
API and the other modules keep working. Player-facing text says "faction" where Phase 1 adds text.

Fields Phase 1 adds (all additive; older saves load and get defaults, see section 8):

| Where | Field | Meaning |
|---|---|---|
| `Nation` | `members` | player UUID to rank (`SOVEREIGN`, `LORD`, `MEMBER`). Empty for AI factions. |
| `Nation` | `invites` | invited player UUID to the day of the invitation |
| `Nation` | `leaving` | member UUID to the day they asked to leave |
| `Nation` | `color` | 0xRRGGBB, also for map borders later (spec 03) |
| `Nation` | `history` | up to 64 `faction/FactionEvent` lines: founded, ended, joined, left, gained, lost, capital |
| `Nation` | `endedDay` | -1 while the faction lives; the day it ended otherwise |
| `Settlement` | `ownerUuid` | the MineColonies owner of a player colony (each settlement keeps its owner, spec 02 section 1.2) |
| `Settlement` | `grantedRanks` | member UUID to the colony rank Colony Nations wrote there (section 4) |

The pure logic is `faction/Factions.java` (no Minecraft classes, unit-tested in `src/test/.../faction/FactionsTest.java`).
`core/FactionService.java` runs it on the live world, posts events and writes colony ranks.

## 2. Membership (spec 02 section 1.2)

### 2.1 Ranks

- **Sovereign:** the player who leads the faction. For a player faction, the founder.
- **Lord:** a member who owns at least one standing settlement of the faction.
- **Member:** any other member.

`Factions.refreshLords` recomputes Lord or Member after every change: a member is Lord if
`ownerUuid` of some non-ruined settlement of the faction equals their UUID. The Sovereign stays Sovereign.

### 2.2 Founding and grouping

- A player whose colony is recorded and who is in no faction founds one (`Factions.newPlayerFaction`): they are its
  Sovereign and the colony is its capital (spec 08 section 1.1 default: "the first colony they found").
- With `factions.playerColoniesFormOneFaction` (default on), a player's next colony joins the faction they belong to,
  whatever their rank. This replaces the Nations spec's old default of one nation per colony (spec 02, "Relationship
  to other modules").
- Older saves have one nation per colony. When the world loads, `Factions.groupPlayerFactions` keeps each Sovereign's
  oldest faction (by `foundedDay`, then id), moves the other factions' settlements into it, and ends the others.
  Their relations and ledgers stay on record with the ended faction. *Simplification:* the kept faction does not
  inherit the ended factions' relations with AI factions.

### 2.3 Invitations

- The Sovereign or a Lord invites a player: `/colonynations faction invite <player>`. Members cannot invite.
- The invitation stays valid for `factions.inviteDays` days (default 7, **flagged**: the spec gives no number).
- `/colonynations faction accept <faction>`:
  - A player in no faction joins as Member (Lord if they own a settlement of the faction).
  - A player who is the only member of their own faction brings all its settlements, and that faction ends.
  - A player in a faction with other members must leave it first (the spec's open decision: one faction per player).

### 2.4 Leaving

- `/colonynations faction leave` asks to leave; `/colonynations faction stay` takes it back.
- After `factions.leaveCooldownDays` days (default 3, the spec's open decision), on the next new day:
  1. The member leaves the faction.
  2. Every standing settlement they own goes with them into a new faction, with them as Sovereign. The first of
     those settlements is its capital.
  3. The faction left loses Stability (spec 02 section 1.2: "a Stability penalty for the faction").

  Formula: `stability' = clamp(stability - P, 0, 100)`, with `P = factions.leaveStabilityPenalty` (default 5,
  **flagged**: the spec gives no number). Stability is Government v2's 0 to 100 scale (spec 01). A player faction
  that has not adopted a government yet has no Stability, so nothing changes.

  Worked example: a faction at Stability 62.0 loses a Lord. `62.0 - 5 = 57.0`, inside 0 to 100, so Stability is 57.0.
  At Stability 3.0 it would be `clamp(-2.0, 0, 100) = 0`.
- Cooldown check: a leave asked on day `d0` completes on the first new day `d` with `d - d0 >= cooldown`. With
  cooldown 3, asked on day 10: day 12 gives `2 < 3`, so still a member; day 13 gives `3 >= 3`, so the member leaves.
- **Flagged defaults:**
  - The Sovereign cannot leave while the faction has other members (`SOVEREIGN_MUST_STAY`). The spec does not say how
    leadership passes between players. Passing the Sovereign's seat to another player is an open question (Q-F2).
  - A sole member cannot leave (`SOLE_MEMBER`): their faction would be the same faction.

## 3. Capital (spec 02 section 1.3, spec 08 section 1.3)

- At founding the capital is the first settlement (AI: the settlement that hosts the leader; player: the first colony).
- It stays until the faction loses it. Phase 1 knows two ways to lose it:
  - The colony is deleted (MineColonies `ColonyDeletedModEvent`). An AI settlement becomes a ruin; a player
    settlement's record is removed.
  - The settlement leaves the faction (its owner leaves).
- Capture in war comes with Government Phase 4 and 5; abandonment with spec 08.
- When it is lost, `Factions.nextCapital` picks the next one at once among the faction's standing settlements, in
  this order (spec 08 section 1.3):
  1. Highest tier (Hamlet < Village < Town < City).
  2. Then highest population.
  3. Then highest connectivity. **Skipped in Phase 1**: connectivity is spec 02 Phase 3.
  4. Then shortest distance to the old capital. *Simplification:* straight-line distance in blocks
     (`dx^2 + dz^2` in the same dimension) instead of the spec's "cost distance". A settlement in another dimension
     counts as farthest.
  5. Then the oldest settlement (`foundedDay`), then the settlement id. *Added by us*, so the choice is always
     deterministic.
- With no standing settlement left, the faction ends (spec 08: "No settlements left: the faction is destroyed").
- Not yet done (spec 08 Phase 1): the Legitimacy and Stability shock of losing a capital, outposts (spec 05) being
  eligible only when no full settlement remains, and the leader moving.

Worked example (unit test `theCapitalPassesByTierThenPopulationThenDistance` and
`aDeletedCapitalColonyPassesTheCapitalByTheSpecOrder`): a faction holds Oakvale (capital, at x 0), Farmoor (x 5000)
and Nearby (x 800), all Hamlets with the same population. Oakvale's colony is deleted.
- Tier: all Hamlet, tie.
- Population: equal, tie.
- Distance to the old capital: Farmoor `5000^2 = 25,000,000`, Nearby `800^2 = 640,000`.

Nearby is the new capital.

## 4. Colony ranks across the faction (spec 02 section 1.2)

MineColonies stores ranks per colony and has no colony-to-colony rank (ground truth section 2), so Colony Nations
writes each member's rank into every faction colony they do not own.

| Faction rank | MineColonies rank written |
|---|---|
| Sovereign | Officer |
| Lord | Officer |
| Member | Friend |

How `FactionService.syncRanks` runs (on accept, every new day, and every 1200 ticks; only for loaded colonies):
1. For each member who is not the colony's owner:
   - Not in the colony's player list: add them with `IPermissions#addPlayer(UUID, name, Rank)` and record the grant in
     `Settlement.grantedRanks`. The name is the online or cached profile name, or the UUID when neither is known.
   - Listed with the rank Colony Nations granted, and the faction rank now maps to another colony rank: change it with
     `setPlayerRank`.
   - Listed with any other rank (the owner set it by hand, or they were there before): left alone.
2. For each recorded grant whose player is no longer a member: the grant record is dropped, and the player is removed
   with `removePlayer` only if they still hold exactly the rank Colony Nations wrote.

So a rank the owner set by hand is never changed or removed. `factions.syncColonyRanks` (default on) turns this off.

## 5. Identity: colour

`color = HSB(hue, 0.65, 0.90)` with `hue = frac((hash(id) & 0x7fffffff) * 0.618033988749895)`, where `hash` is Java's
`String#hashCode` and `frac(x) = x - floor(x)`. Stepping the hue by the golden-ratio fraction spreads colours of
factions with nearby ids around the colour wheel. HSB to RGB is the standard formula (as in `java.awt.Color.HSBtoRGB`).

Worked example, faction id `n1`:
- `hash("n1") = 110 * 31 + 49 = 3459` ('n' is 110, '1' is 49).
- `3459 * 0.618033988749895 = 2137.7796`, so the hue is `0.779567`.
- Sector `floor(0.779567 * 6) = 4`, `f = 4.6774 - 4 = 0.6774`.
- `p = 0.90 * (1 - 0.65) = 0.315`, `t = 0.90 * (1 - 0.65 * (1 - 0.6774)) = 0.7113`.
- Sector 4 gives `(r, g, b) = (t, p, 0.90) * 255`, rounded: `(181, 80, 230)`, which is `#b550e6`.

Banners, culture, geography and goals come in Phases 2 and 4.

## 6. Ended factions

An ended faction (`endedDay >= 0`) stays in the save, with its relations, ledger and history, but no longer acts:
- AI diplomacy, successions, founding of neighbours, events, news and border syncing skip it.
- It is not listed on the Nations page, in `Diplomacy.nationsOf`, or as anyone's faction.
- Its capital id stays on record (older code reads a capital without a null check).

## 7. Events and API (spec 02, "Public API")

NeoForge events on `NeoForge.EVENT_BUS` (package `api/event`):

| Event | When |
|---|---|
| `FactionFoundedEvent(factionId, sovereign)` | a player faction is founded (AI factions at world generation are reported by `SettlementFoundedEvent` as before) |
| `FactionEndedEvent(factionId)` | a faction ends ("destroyed" in the spec) |
| `FactionMemberEvent(factionId, player, joined)` | a member joins or leaves |
| `SettlementFactionEvent(settlementId, factionId, joined)` | a settlement joins or leaves a faction |
| `CapitalChangedEvent(factionId, oldCapital, newCapital)` | the capital moves |
| `FactionMetEvent(factionId, who)` | a player meets an AI faction for the first time (fires from `Diplomacy.learn` and `Diplomacy.meet`) |

"Goal changed" is `GoalChangedEvent` (Phase 4, section 13.7). Queries on `INationsApi`: `factionOfPlayer(UUID)`, `factionMembers(String)`,
`factionEnded(String)`. Phase 3 adds network events and queries (section 12.11).

## 8. Saves

- No schema bump: every new field has a default, and `Factions.ensureDefaults` fills older saves when the world
  loads and every day (members from `ownerUuid`, colour, a "founded" history line, settlement owners).
- Downgrading to a build without Phase 1 drops the new fields (Gson ignores unknown fields): factions fall back to the
  old one-nation-per-colony records. Ranks Colony Nations wrote stay in the colonies until removed by hand.
- Phase 2 adds `Settlement.visitedBy` (player UUIDs that have been there) and `WorldState.factionPins` (player UUID to
  pinned faction ids). Both default to empty; null values from a damaged save are repaired on load. No schema bump.

## 9. Config (section `factions`)

| Key | Default | Meaning |
|---|---|---|
| `enabled` | true | The Factions module. Off: no invitations, no rank writing, no capital transfer, no grouping; records stay. |
| `playerColoniesFormOneFaction` | true | A player's colonies form one faction (spec 02). Off: one faction per colony. |
| `syncColonyRanks` | true | Write members' colony ranks (section 4). |
| `leaveCooldownDays` | 3 | Days from asking to leave until leaving (spec default). |
| `leaveStabilityPenalty` | 5.0 | Stability lost when a member leaves (flagged default). |
| `inviteDays` | 7 | Days an invitation stays valid (flagged default). |
| `panel` | true | The Faction panel (section 11). Off: the server answers panel requests with "turned off". |
| `network.*` | | The faction network (section 12.9) |
| `goals.*` | | Faction goals (section 13.6) |

`nations.groupPlayerColonies` (the old switch) is no longer read.

## 10. Tests

- Unit tests (`FactionsTest`, 14): grouping, Lord rank from owning a settlement, invitations need a rank and expire,
  a solo Sovereign brings their settlements, a member of a larger faction must leave first, leaving with settlements
  after the cooldown and its Stability cost, sole members, the capital order, ending with no settlements, deleted
  capital colonies, the old rule with factions off, grouping older saves, defaults for old nations, the colour formula.
- GameTest `FactionGameTests.factionMembershipAndCapital` (batch `colonynations_factions`): three real colonies, two
  players; one faction per player; invite and accept; Officer ranks written both ways and a hand-set rank kept;
  leaving after the cooldown takes the colony and the written ranks back; deleting the capital colony moves the
  capital; deleting the last colony ends the faction; the events and API answer.

## 11. Faction panel (Phase 2, spec 02 section 5)

### 11.1 Opening

- Key `key.colonynations.panel`, default **comma**, in the Controls category "Colony Nations" (`ui/FactionKeys.java`).
  Why comma: Scott's `options.txt` (read 2026-12-06, file dated 06:51 UTC) binds every letter A to Z to some mod,
  O included (Iris shader packs); K and J are taken by Xaero's World Map x MineColonies (spec 02 section 3). Free keys
  found there: comma, semicolon, F4, F6, F12, keypad 6 and 7. The full list is [keybinds.md](keybinds.md).
- On the first client tick in a world, any other key mapping on the same key is logged
  (`[colonynations] the Faction panel key (...) is also bound to ...`), so a clash in another pack shows up.
- A key press sends `RequestFactionListPayload`; the answer (`FactionListViewPayload`) opens `ui/WindowFactions`
  (layout `assets/colonynations/gui/factions.xml`, drawn on MineColonies' town hall book texture). While open, the
  panel asks for fresh data every 100 client ticks (5 seconds).

### 11.2 Met factions only (the discovery filter)

All of it is `faction/FactionDirectory.java` (pure, unit-tested); the server builds every packet from it
(`core/FactionPanelService.java`), so the client never receives a faction the player has not met.

- **Holders** of the viewer's knowledge: the viewer, their faction's id, every member of that faction, and its owner.
- **Insight** of the viewer about faction F = the highest `Diplomacy.insight(F, h)` over the holders (-1 = unknown,
  0 heard of, 1 met, 2 dealt with, 3 trusted; Colony Nations' existing levels, docs/12-phase-3.md). The viewer's own
  faction counts as 3. Simplification: members share what they know in full (spec 02 section 2 "Knowledge" asks for
  shared knowledge but gives no rate).
- **Listed:** factions with insight >= 0 that are not ended and not the viewer's own, by name then id. The own
  faction is the first card.
- **Detail request** for a faction with insight < 0 (or ended, or not existing) is answered with "Unknown faction"
  and no name, leader, settlement or tab; the faction id the client sent is echoed back, nothing else.
- How players meet factions is unchanged from Phases 1 to 6 of Colony Nations: coming within `simulation.wakeRadius`
  blocks (default 160) of one of their settlements (`DiplomacyService.discover`), talking to its people (`TalkService`), envoys and treaties, and introductions
  through allies. Phase 2 adds one thing: a meeting now counts for the player's whole faction (`meetingFactions`), and
  coming that close records the player in `Settlement.visitedBy` ("visited").

**Worked example** (unit test `membersShareWhatTheirFactionKnows`): p1 and p2 are in one faction; p2 has dealt with
Aldford (insight 2) and the faction has heard of Northmark (insight 0). For p1: insight(Aldford) = max(-1 for p1,
-1 for the faction, 2 for p2) = 2, insight(Northmark) = 0, so the list is Aldford, Northmark. A stranger sees nothing.

### 11.3 What each insight level shows

| Shown | Heard of (0) | Met (1) | Dealt with (2+) | Own faction |
|---|---|---|---|---|
| Name, colour | yes | yes | yes | yes |
| Capital location | rounded to 250 blocks | rounded until visited | same | exact |
| Leader name and title, portrait | no (banner) | yes | yes | Sovereign |
| Government, culture | no | yes | yes | yes |
| Government traits, council, character | no | no | yes | n/a |
| Standing, opinion, treaties | no | yes | yes | n/a |
| Settlements tab (all holdings) | no | yes | yes | yes |
| Population | no | about, rounded to 5 | about | exact |
| Military strength | no | band (Weak to Mighty) | band | band and number |

- **Approximate location:** `approx(c) = round(c / 250) * 250` for x and z, exact once the viewer or a fellow member
  has been within `simulation.wakeRadius` blocks of it (or it is their own). Example: (52 610, 9 130) shows as (52 500, 9 250):
  52 610 / 250 = 210.44 -> 210 -> 52 500; 9 130 / 250 = 36.52 -> 37 -> 9 250.
- **Shown population:** `round(pop / 5) * 5`, for example 33 -> 6.6 -> 7 -> 35.
- **Military strength** (until spec 04's Balance of Power): the sum of `Strength.of(s)` over standing settlements,
  `Strength.of(s) = round(population * (0.5 + 0.5 * average building level))` (existing Colony Nations formula),
  shown as its band (`Strength.rank`).
- **Distance** (for sorting): straight line on x and z from the viewer's capital (or first owned settlement) to the
  faction's capital; unknown when either is missing or in another dimension.

### 11.4 Cards and tabs

- **Card:** portrait or banner, name in the faction colour (a star when pinned), leader line (for a Polis: "Leading
  Strategos Hildegard of Ostmark Hall"), government and culture, standing with opinion, treaties and military band.
- **Sort:** own faction first, pinned next, then by name, military (high first), opinion (high first) or distance
  (near first); unknown values last. **Search** filters on name, leader and identity text.
- **Tabs, other factions:** Overview (leader, government via the Government page's rows, culture, religion, goals,
  capital and founding day, Balance of Power, last 6 history lines), Settlements (each holding with type, tier,
  population, defence band, location and a Map button), Statistics, Relations (their standing with you, treaties,
  wars, their relations with factions you know), Diplomacy (how to deal with them: in person, by envoy from the
  Nations page). **Own faction:** Members (ranks, leaving, open invitations) instead of Diplomacy.
- **Pin:** a per-player favourite, stored in the save (`WorldState.factionPins`).
- **Show on map:** sends the settlement's location to the player's chat (exact or rounded as above); clicking it
  copies the coordinates. A Xaero's World Map waypoint is spec 03's job (Xaero is a soft dependency there).

### 11.5 Simplifications and placeholders (spec 00 Rule 1 labels)

- **Portrait (simplification):** a MineColonies citizen model, not a rendered head or layered sprite. Its look comes
  from the leader's seed: female when bit 1 of the seed is set, texture id = bits 8 to 15 (MineColonies takes it
  modulo its number of textures, `ISimpleModelType#getTexture`). Colony Nations stores no gender or face for leaders.
  The texture style stays "default": mapping a style pack to MineColonies' citizen texture styles is `UNVERIFIED`.
  Whether the citizen renders correctly with no colony on the client is `UNVERIFIED` until seen in game (R-F4); the
  window falls back to a banner if the model cannot be made.
- **Banner (simplification):** a plain vanilla banner of the dye nearest the faction colour (squared RGB distance to
  each dye's text colour), not the colony's own flag: AI factions have no MineColonies colony flag while abstract.
- **Not built yet, shown as such:** state religion (spec 07), goals (Phase 4), Balance of Power diplomacy and economy
  bars and rank (spec 04), territory (spec 03), treasury (spec 06), outposts (spec 05), wars. The panel says "none
  yet" or "not measured yet" instead of inventing values.

### 11.6 Packets

| Payload | Direction | Content |
|---|---|---|
| `RequestFactionListPayload` | client to server | nothing |
| `FactionListViewPayload` | server to client | own faction id, up to 512 cards, status line |
| `RequestFactionDetailPayload` | client to server | faction id, action (a tab, `pin`, or `map:<settlement id>`) |
| `FactionDetailViewPayload` | server to client | faction id, tab, tab list, title, portrait, up to 256 rows, status |

Every server handler re-checks the discovery filter; the client is never trusted.

### 11.7 Phase 2 tests

- Unit tests `FactionDirectoryTest` (10): unmet factions never appear; the own faction is viewable but not listed;
  members share knowledge; ended factions drop out; approximate locations until visited; a fellow member's visit
  counts; distance from the capital and across dimensions; rounded population and ruins; pins and visits survive a
  save round trip. `KeybindRegistryTest` (3): no in-house default uses a key listed as taken, no two in-house keys
  clash, the spec's K and J conflicts are recorded and the Journal is off J.
- GameTest `FactionPanelGameTests.factionPanelShowsOnlyMetFactions` (batch `colonynations_factionpanel`): one player
  faction and three AI factions; the list and every detail tab are encoded and decoded as on the wire, and the raw
  bytes are searched for the unmet faction's name, leader and settlement id; a heard-of faction shows only its rounded
  capital location; a met faction shows its leader, and its settlement location turns exact after a visit; pin and
  show-on-map work.

## 12. Faction network (Phase 3, spec 02 section 2 and 2.1)

Code: `faction/Network.java` (pure, unit-tested in `NetworkTest`), run every dawn by `core/FactionService#runNetwork`
for every faction that has not ended. Config: section `factions.network` (section 12.9). All numbers below are game
balance chosen for this mod, not historical claims (spec 00 Rule 1 covers history only).

### 12.1 Links

Two settlements of one faction in the same dimension are linked. With straight-line distance `d` between them:

```
effective distance  e = d x 0.5 when an open faction road joins them (roadFactor), else d
link quality        q = H / (H + e)                       H = halfDistance = 1000 blocks
                      x 0.5 if the route passes a settlement of a faction that is Unfriendly toward this one
                      x 0.8 if it passes a settlement of any other faction (Cold, Neutral, Cordial, Friendly, Allied)
                    blocked (no link) if it passes a settlement of a faction that is Hostile toward this one
```

"Passes" means the straight segment between the two settlements comes within (that settlement's radius +
`zoneBlocks`) of the other settlement's centre; radius is 48 by default, `zoneBlocks` 200, so 248 blocks.
**Simplification:** this stands in for territory until spec 03 adds borders, and for route safety (hazards) until
Colony Minds' hazard map can be read. Standing is the one Diplomacy already uses (opinion below -55 is Hostile,
-55 to -25 Unfriendly). Ruins and ended factions are ignored.

### 12.2 Connectivity

```
C(capital) = 100
C(s)       = 100 x the best product of link qualities over any path from s to the capital (0 if none)
cut off    = C(s) = 0: no unblocked path to the capital
```

Best path is Dijkstra on the product (all qualities are in (0, 1], so the product only falls along a path). A
faction without a standing capital has C = 0 everywhere. Values are rounded to 2 decimals.

**Worked example** (the `NetworkTest` setup and the in-game test): capital A at (0, 0), B at (800, 0) with an open
road to A, C at (2000, 0), D at (0, 3000).

| Link | d | e | q |
|---|---|---|---|
| A-B | 800 | 400 (road) | 1000 / 1400 = 0.7143 |
| A-C | 2000 | 2000 | 1000 / 3000 = 0.3333 |
| A-D | 3000 | 3000 | 1000 / 4000 = 0.25 |
| B-C | 1200 | 1200 | 1000 / 2200 = 0.4545 |
| B-D | 3104.8 | 3104.8 | 1000 / 4104.8 = 0.2436 |

- B = 100 x 0.7143 = **71.43**.
- C = 100 x max(0.3333 direct, 0.7143 x 0.4545 = 0.3247 via B) = **33.33**.
- D = 100 x max(0.25 direct, 0.7143 x 0.2436 = 0.1740 via B) = **25**.
- Cut the road A-B: B = 1000 / 1800 = **55.56**; C stays 33.33 (via B would be 0.5556 x 0.4545 = 0.2525).
- An Unfriendly faction's settlement X at (0, 1500): A-D passes it (distance 0), so q(A-D) = 0.25 x 0.5 = 0.125.
  B-D does not (X is 386.5 blocks from that segment, more than 248), so D = 100 x 0.1740 = **17.40** via B.
  If X's faction were Neutral instead: q(A-D) = 0.25 x 0.8 = 0.2, D = **20**.
- A Hostile faction's settlement Y at (100, 2850) lies within 248 blocks of A-D (100), B-D (58) and C-D (0):
  every link to D is blocked, D is **cut off**.

### 12.3 Cut-off settlements (spec 02 section 2.1)

Each day a settlement is cut off: it gets none of the bonuses below, a simulated settlement loses `cutOffMorale`
(1) morale, and the faction loses `cutOffStability` (0.25) Stability per cut-off settlement (0 to 100 scale, spec 01
Government state). The faction history records "cut off" and "connected again"; `SettlementCutOffEvent` is posted
both ways. **Simplification:** only a hostile route cuts a settlement off, not distance, so a player's colonies far
apart (players have no road tool yet) are never punished for distance alone; low connectivity only scales the
bonuses down.

### 12.4 Roads

`FactionRoad(a, b, startDay, doneDay)`, stored on the faction. **Simplification:** abstract; Colony Nations places no
road blocks. AI factions (switch `aiRoads`) build one road at a time: the shortest unblocked link without a road,
at most `maxRoadBlocks` (2000) long, with exactly one end already joined to the capital by roads (the capital
counts). The capital pays `roadStonePer100` (5) stone and `roadWoodPer100` (2) wood per 100 blocks from its
stock, and only while Colony Nations simulates it; the road opens after ceil(d / `roadBlocksPerDay`) days (200 a day).
Example: B-C, 1200 blocks: 60 stone, 24 wood, 6 days. Roads to a settlement that left the faction or is a ruin are
dropped. A road can be cut (`FactionService#cutRoad`, for events and war addons): it is removed, recorded, and
connectivity is recomputed at once. Player factions do not build roads yet (Q-F13).

### 12.5 Freight (abstract fallback; Logistics Redesign's Freight Dock is not used yet)

For each resource, every connected simulated settlement offers `freightShare x min(stock, surplus) x C / 100`
(`freightShare` 0.25; surplus is Colony Nations' daily surplus, `Settlement.lastSurplus`). Settlements that offer
nothing and hold less than 7 days of consumption (`EconomyRules.BUFFER_DAYS`) want the shortfall. Moved =
min(offered, wanted), taken from offerers in proportion to their offer and given to the others in proportion to
their shortfall. Example (unit test): B holds 300 food with a surplus of 100: offer = 0.25 x 100 x 0.7143 = 17.86;
A, C and D each want 70 (10 citizens x 1.0 food x 7 days), so each gets 17.86 / 3.

### 12.6 Reinforcement (a hook; no combat yet)

The defence a settlement s could receive: the sum over every other connected settlement t of
`reinforcementShare x defence(t) x q(t, s) x role factor` (`reinforcementShare` 0.25; role factor 1.5 for a fortress,
1 otherwise). Example: A (defence 20) to B: 0.25 x 20 x 0.7143 = 3.57; as a fortress 5.36. Shown in the own
faction's panel only; war rules (Government Phases 4 and 5) will use it.

### 12.7 Migration (abstract fallback, ground truth "Migration", R-F5)

At most one citizen a day per faction. From: the connected simulated settlement with the lowest morale among those
with at least 3 people that are unhappy (morale below 40) or over their housing. To: the connected simulated
settlement with morale 50 or more and the most free housing (at least 1). Chance = `migrationChance` x C(from) /
100 x C(to) / 100, rolled from a seed of the day and the faction id (repeatable). Example: B (morale 20, C 71.43) to
the capital (C 100): 0.25 x 0.7143 x 1 = 17.9 % a day. Real MineColonies colonies are never changed: MineColonies has
no citizen-transfer API (ground truth).

### 12.8 Knowledge (fallback, R-F5) and settlement roles

- **Knowledge:** K = the highest library + school + university level sum among connected settlements. Each connected
  settlement builds `min(knowledgeMax, knowledgePerLevel x K x C / 100)` faster (0.02 and 0.2). Example: a capital
  with library 2 and school 1 gives K = 3; the capital builds 0.02 x 3 = 6 % faster, B 0.02 x 3 x 0.7143 = 0.0429,
  stored rounded to 2 decimals as 0.04 (4 %). Applied in
  `Economy.construct` to simulated settlements; MineColonies research is not touched.
- **Roles** (datapack folder `settlement_roles/`, generated by `tools/textgen/factions.py`): capital (only the capital;
  +10 % goods and luxuries), breadbasket (needs a farmer; +15 % food), mining town (needs a miner; +15 % stone and
  ore), port (needs a fisherman; +5 % food, +10 % goods), fortress (needs a guard tower; reinforcement x 1.5),
  outpost (never chosen here; spec 05 assigns it). Score = sum of weight x building level over the role's match list;
  the best score above 0 wins, ties by id. The production bonus scales with connectivity:
  `1 + (bonus - 1) x C / 100`; a breadbasket at C 71.43 makes 1 + 0.15 x 0.7143 = 1.107 x food. Applied in
  `Economy.production` to simulated settlements. **Simplification:** roles are chosen from buildings until the
  Government's ministries pick them (Government Phase 3).
- **Shared treasury:** not built; it needs the emerald economy (spec 06).

### 12.9 Config (section `factions.network`)

| Key | Default | Meaning |
|---|---|---|
| `enabled` | true | The network. Off: nothing is computed, nobody is cut off, the bonuses stop, stored values are cleared at dawn |
| `halfDistance` | 1000 | H in 12.1 |
| `roadFactor` | 0.5 | Share of its length an open road counts as |
| `unfriendlyFactor` | 0.5 | q multiplier past an Unfriendly faction |
| `foreignFactor` | 0.8 | q multiplier past any other faction |
| `zoneBlocks` | 200 | Added to a settlement's radius for "passes" |
| `freightShare` | 0.25 | 12.5 |
| `migrationChance` | 0.25 | 12.7 |
| `knowledgePerLevel`, `knowledgeMax` | 0.02, 0.2 | 12.8 |
| `reinforcementShare` | 0.25 | 12.6 |
| `cutOffMorale`, `cutOffStability` | 1, 0.25 | 12.3 |
| `aiRoads` | true | 12.4 |
| `roadStonePer100`, `roadWoodPer100`, `roadBlocksPerDay`, `maxRoadBlocks` | 5, 2, 200, 2000 | 12.4 |

### 12.10 What is simulated and what is measured

Effects that change a settlement (freight, migration, morale loss, knowledge and role bonuses) apply only to
settlements Colony Nations simulates (`WorldSim.simulated`: AI towns while no player is near). MineColonies colonies,
players' and awake AI towns, are measured (connectivity, cut-off, role, shown in the panel) but not changed:
MineColonies is the truth for them. Faction Stability does fall for any cut-off settlement.

### 12.11 Events, API, saves

- Events: `SettlementCutOffEvent(settlementId, factionId, cutOff)`, `FactionRoadEvent(factionId, a, b, stage)` with
  stage `started`, `built` or `cut`.
- `INationsApi`: `connectivity(settlementId)`, `cutOff(settlementId)`, `settlementRole(settlementId)`.
- Saves: `Nation.roads`, `Nation.network` (yesterday's numbers), `Settlement.connectivity` (-1 = not measured),
  `cutOff`, `cutOffDays`, `role`, `knowledgeBonus`. All default; nulls from a damaged save are repaired on load. No
  schema bump. Values of a settlement that left its faction are cleared at dawn (`Network.clearOrphans`).
- Open borders (R-F7): the Friend rank an open-borders treaty gives in AI colonies now goes to every member of the
  player faction, not only its Sovereign.

### 12.12 Panel

Own faction: the Settlements tab shows each settlement's connectivity, role, knowledge bonus and reinforcement, or a
cut-off warning with its day count, then the faction's roads (open or being built). The Statistics tab shows
yesterday's roads, freight moved, migrants, cut-off settlements and knowledge level. Other factions: only the role of
a settlement the player has visited; connectivity is never sent.

### 12.13 Phase 3 tests

- Unit tests `NetworkTest` (15): the worked example, road cut, Unfriendly and Neutral routes, Hostile cut-off and
  reconnection, morale and Stability loss, AI road planning, cost and completion, freight, migration, knowledge,
  roles and their bonus, reinforcement, a save round trip, roads to lost settlements, clearing settlements that left,
  segment distance.
- GameTest `FactionNetworkGameTests.connectivityRecomputesWhenARoadIsCut` (batch `colonynations_factionnetwork`):
  the worked example through the live daily step; cutting the road recomputes B at once and posts the road event; a
  Hostile camp cuts D off (event, morale, Stability, history); removing it reconnects D; the API agrees; a player's
  own faction shows the network view in the panel and a met foreign faction's panel never carries its connectivity.

## 13. Faction goals (Phase 4, spec 02 sections 3 and 4)

Pure logic: `faction/Goals.java` (selection, review, effects, interactions, drift) and `faction/Terrain.java` (the
terrain profile), unit-tested in `GoalsTest`. `core/FactionService#runGoals` runs them at dawn. Data:
`data/colonynations/colonynations/goals/` (11 goals) and `goal_interactions/` (11 entries), generated by
`tools/textgen/factions.py`. Only AI factions have goals: a player runs their own faction.

### 13.1 Goals and their government weights

The 11 goals of spec 02 section 3.2. A government weight other than 1 is a historical claim and cites the Historical
Basis appendix ([../government/historical-basis.md#basis-goals](../government/historical-basis.md), section 14):
2.0 = documented main aim, 1.5 = documented secondary or partial aim, 0.5 = documented opposition, 1 = no documented
aim found (neutral). Every government pursues at least one goal (validator and `GoalsTest` check it).

| Goal | Weights above 1 (below 1) | Actions | Needs (build planner) | Treaty factors |
|---|---|---|---|---|
| Territorial Expansion | Military Order 2, Sapa 2, Sultanate 2 | found 1.5, road 1.2 | housing 1.3, defense 1.1 | expansion 1.5, peace 0.8 |
| Maritime Commerce | Merchant Republic 2, Jarldom 1.5 (Shogunate 0.5) | trade 1.6, road 1.1, found 1.1 | production 1.2 | trade 1.6 |
| Raiding and Tribute | Jarldom 2, Clan Chiefdom 1.5 | raid 2.0, tribute 1.5, trade 0.8 | defense 1.3 | security 1.1, peace 0.7 |
| Monumental Legacy | Pharaonic 2, Holy Lordship 1.5 | found 0.85 | prestige 1.6, production 1.1 | prestige 1.5 |
| Faith Propagation | Military Order 2, Ecclesiastical 1.5 | missionaries 2.0, found 1.1 | prestige 1.2 | faith 1.6 |
| Self-Sufficient Seclusion | Shogunate 2 | trade 0.4, found 0.7 | food 1.2, production 1.1, defense 1.2 | independence 1.6, trade 0.6, expansion 0.6 |
| Mineral Wealth | Mining Free Town 2, Polis 1.5 | trade 1.2, found 1.1 | production 1.5 | trade 1.3 |
| Hegemony | Monarchy 2, Holy Lordship 1.5, Sultanate 1.5, Polis 1.5 | tribute 1.6, found 1.1 | defense 1.2, prestige 1.1 | security 1.3, prestige 1.2, independence 0.8 |
| Homeland Defense | Clan Chiefdom 2 | found 0.8, raid 0.8 | defense 1.8 | security 1.5, peace 1.2, expansion 0.6 |
| Civic Prestige | Polis 2, Merchant Republic 1.5 | trade 1.1, raid 0.6 | prestige 1.3, housing 1.1 | knowledge 1.6, prestige 1.2 |
| Provisioning and Infrastructure | Sapa 2, Pharaonic 1.5 | road 1.8 | food 1.6, housing 1.1 | trade 1.1, security 1.1 |

The climate, terrain, culture, trait and personality multipliers (0.5 to 1.6) are game-balance values; see the
generator for the full tables. Spec 02's suggested Sultanate fit for Faith Propagation was not found in a source read
here and stays 1 (R-F22).

### 13.2 Terrain of the capital region

`Terrain.classify` reads biome tags at 17 points: the capital's centre, 8 points on a ring of 64 blocks and 8 on a
ring of 192 blocks. Tags come from the generator's biome source (`worldgen/TerrainProbe#biomeTags`), so no chunk is
loaded or generated. Each capital is probed once and the result is saved on the settlement (`Settlement.terrain`).

| Terrain | Rule | Tags |
|---|---|---|
| coastal | any ring sample is ocean or beach (or the region is an island) | `BiomeTags.IS_OCEAN`, `IS_DEEP_OCEAN`, `IS_BEACH` |
| island | at least 75 % of the far ring is ocean | ocean tags |
| riverine | the centre or any near-ring sample is a river | `BiomeTags.IS_RIVER` |
| mountain, plains, forest, desert | the centre has it, or at least 35 % of all samples | `BiomeTags.IS_MOUNTAIN` + `c:is_mountain`; `Tags.Biomes.IS_PLAINS`; `BiomeTags.IS_FOREST`, `IS_TAIGA`, `IS_JUNGLE`; `Tags.Biomes.IS_DESERT`, `BiomeTags.IS_BADLANDS` |
| inland | not coastal | |

The tag ids are read from the Java constants, so a renamed tag fails the build. `IS_OCEAN`, `IS_TAIGA`, `IS_JUNGLE`,
`Tags.Biomes.IS_PLAINS` and `IS_DESERT` are used by MineColonies 1.1.1420 itself; `c:is_mountain` was checked in
Government Phase 0; the other constants are checked by the compiler only (CI). Spec 02's "emerald-bearing mountains"
is the mountain terrain (labeled simplification, Historical Basis section 14).

### 13.3 Selection

```
score(goal) = G(government) x C(climate) x product of T(terrain id) x K(culture) x product of L(leader trait)
              x product of R(government trait) x product of P(personality) x J
J = 0.95 + 0.10 x u,  u in [0, 1) from SplittableRandom(seed xor goal-id hash x 0x9E3779B97F4A7C15)
```

A factor not listed in the goal's table is 1. The seed is the government's seed (`GovState.seed`), or the faction id's
hash, so the choice is deterministic for a given seed (GameTest). The highest score is the primary goal and the next
the secondary. Scores are saved (`Nation.goalScores`, rounded to 2 places) for the panel and debugging.

**When goals are chosen.** At dawn (`runGoals`), for AI factions that have not ended:

- At once when the faction has no goal (reason `founded`), or when its basis changed: a new leader (`leader`), a new
  government (`government`) or a new capital (`capital`). The basis is `leaderName#leaderSeed|government|capital`.
  A forced choice ignores the current goals.
- Otherwise every `reviewDays` (30) days (`review`). A new goal must beat the current one by `hysteresis` (15 %):
  `best < current x 1.15` keeps the current goal. The secondary is reviewed the same way, excluding the primary.

**Worked examples** (J left out; `GoalsTest` checks each value):

1. *Coastal Jarldom* (cold climate, Northfolk, no traits): Raiding = 2.0 x 1.1 (cold) x 1.15 (coastal) x 1.15
   (Northfolk) = **2.91**; Maritime Commerce = 1.5 x 1.5 (coastal) = **2.25**; Homeland Defense = 1.1 x 1.1 = 1.21.
   Goals: Raiding and Tribute, then Maritime Commerce (spec: "a Jarldom capital on a coast raises Raiding and
   Tribute and Maritime Commerce"). J cannot reorder them: 2.91 x 0.95 = 2.76 > 2.25 x 1.05 = 2.36.
2. *Inland Jarldom* (forest, inland): Raiding = 2.0 x 1.1 x 1.15 = 2.53; Homeland Defense = 1.1 x 1.2 (forest) x 1.2
   (inland) x 1.1 = **1.74**; Maritime Commerce = 1.5 x 0.75 (inland) = 1.13. Goals: Raiding, then Homeland Defense
   (spec: "an inland Jarldom raises Homeland Defense").
3. *Sapa Empire* (highland; mountain, inland; Valeborn; agrarian and bureaucratic; wise leader; peaceful):
   Provisioning = 2.0 x 1.15 x 1.1 x 1.15 x 1.15 x 1.4 x 1.3 x 1.1 = **6.70**; Homeland Defense = 1.15 x 1.2 x 1.2 x
   1.15 = 1.90; Territorial Expansion = 2.0 x 0.9 (mountain) x 1.1 (Valeborn) x 0.8 (peaceful) = 1.58. A peaceful
   mountain empire provisions first.
4. *Merchant Republic* (maritime; coastal, riverine; Jadecourt; mercantile; cunning; mercantile and scholarly):
   Maritime Commerce = 2.0 x 1.3 x 1.5 x 1.15 x 1.1 x 1.1 x 1.4 x 1.4 = **10.64**; Civic Prestige = 1.5 x 1.05 x 1.1 x
   1.5 = **2.60**.

### 13.4 From goal to action (spec 02 section 4.1)

The primary goal counts in full and the secondary at half: `w = m1 x (1 + (m2 - 1) x 0.5)`, 1 without goals.

| Action or table | Where the AI reads it | Effect |
|---|---|---|
| found_settlement | `nation/Founding#joinable` | reach = clamp(w, 0.5, 1.5): a new settlement joins a faction whose capital is within `joinDistance` x reach (3000 blocks by default) and that holds fewer than `maxSettlements` x reach settlements; the nearest by distance / reach wins |
| propose_trade | `diplomacy/AiDiplomacy#proposeChance` | daily chance to propose = clamp(0.5 x w, 0.05, 0.95) |
| raid | `AiDiplomacy#raidChance` | against a faction of at most 0.75 of its strength, an incident turns bad with chance clamp(base x w, 0.2, 0.9) instead of base |
| build_road | `faction/Network#planRoad` | the longest road it builds is `maxRoadBlocks` x w |
| send_missionaries, demand_tribute | none yet | hooks: religions (spec 07) and vassals (spec 04, Government) will read them |
| needs | `sim/BuildPlanner` | each need (food, housing, defense, production, prestige) is weighted by w; this is where the spec's "build core building" and "fortify" act |
| factors | `diplomacy/ProposalEvaluator#termsValue` | each treaty factor tag's value is multiplied by w (with the personality weights) |

Example: a Merchant Republic with goals Maritime Commerce and Civic Prestige weighs a trade agreement (trade 8,
peace 1) at 8 x 1.6 + 1 = 13.8 instead of 9 before personality weights (Civic Prestige has no trade factor); its
daily chance to propose is
0.5 x 1.6 x (1 + 0.1 x 0.5) = 0.84.

**Decisions in goal terms.** When a goal drove a decision, the faction history says so: "Brook joined the faction
(Territorial Expansion)", "Raided Ostmark (Raiding and Tribute)", "New goals: Hegemony, then Civic Prestige". The
server log has one info line per goal choice. Treaty choices show their goal reason through the panel's relation
rows (section 13.7). Other AI decisions do not log a goal reason yet (R-F23).

### 13.5 Interaction matrix (spec 02 section 4.2)

Each entry has a target: `goal` (the other faction holds goal b; either order), `weaker` (the other faction's strength
is at most 0.75 of this one's), `any`, or `other_religion` (never matches until spec 07). A match's weight is the
product of the goals' weights (primary 1, secondary 0.5).

| Entry | Kind | Opinion a day | Treaty value |
|---|---|---|---|
| Territorial Expansion vs Homeland Defense | conflict | -0.3 | -2 |
| Territorial Expansion vs Territorial Expansion | conflict | -0.2 | -1.5 |
| Raiding and Tribute vs a weaker faction | conflict | -0.3 | -2 |
| Faith Propagation vs another religion | friction | -0.2 | -1 (inactive until spec 07) |
| Maritime Commerce and Mineral Wealth | solution | +0.25 | +3 |
| Maritime Commerce vs Maritime Commerce | competition | -0.1 | +1 (cartel treaties) |
| Self-Sufficient Seclusion vs anyone | friction | 0 | -3 |
| Monumental Legacy and Mineral Wealth | solution | +0.2 | +2.5 |
| Monumental Legacy and Provisioning | solution | +0.2 | +2.5 |
| Hegemony vs a weaker faction | conflict | -0.15 | -1 |
| Civic Prestige and Civic Prestige | solution | +0.25 | +3 |

```
drift(day)  = sum over matches of opinionPerDay x weight
V_goals     = sum over matches of treatyValue x weight        (added to V_terms of every treaty both ways)
modifier    = clamp(modifier + drift, -opinionCap, +opinionCap)   while drift != 0
            = sign(modifier) x max(0, |modifier| - opinionFade)  while drift = 0 (removed at 0)
```

The modifier is a fixed, non-expiring Opinion modifier "Goals" on the relation (shown in the itemized Opinion).
Example: an expanding Sultanate next to a Clan Chiefdom defending its homeland loses 0.3 Opinion a day and reaches
the cap of -25 after 84 days (25 / 0.3 = 83.3); each values every treaty with the other 2 lower. If the Clan's goals
change, the -25 fades by 0.5 a day and is gone after 50 days. Conflicts lower Opinion; solutions raise both Opinion
and the value of treaties (and so how many are signed). Threat perception (spec 04) will read the conflicts later.

### 13.6 Config (section `factions.goals`)

| Key | Default | Meaning |
|---|---|---|
| `enabled` | true | Off: goals are cleared at the next dawn, the "Goals" Opinion modifiers removed, every goal effect stops |
| `reviewDays` | 30 | Days between reviews (spec default) |
| `hysteresis` | 0.15 | Margin a new goal needs at a review |
| `opinionCap` | 25 | Largest Opinion from goals between two factions |
| `opinionFade` | 0.5 | Fade per day once the goals no longer interact |

### 13.7 Panel, events, API, saves

- Panel overview (spec 02 section 5, goals "revealed gradually"): nothing until the viewer's faction has dealt with
  the faction (insight DEALT), then the primary goal; both goals and why they were chosen at TRUSTED. Rows under it
  show how the two factions' goals meet (kind and entry), coloured: solution green, conflict amber.
- `GoalChangedEvent(factionId, oldPrimary, oldSecondary, primary, secondary, reason)`.
- `INationsApi#goals(factionId)`: primary then secondary; empty for player factions and before the first choice.
- Saves (no schema bump): `Nation.goal`, `goal2`, `goalDay`, `goalBasis`, `goalReason`, `goalScores`;
  `Settlement.terrain`. Older saves get goals at the next dawn.

### 13.8 Phase 4 tests

- `GoalsTest` (18): content checks (every weight above or below 1 cites a basis; every government pursues a goal),
  the four worked examples, determinism, hysteresis, forced re-choice on leader, government and capital, player
  factions, the action/factor/need blend, reach, every interaction kind, raid and proposal chances, drift cap and
  fade, the terrain profile, a save round trip. `FoundingTest.expansionGoalsReachFartherAndLogTheGoal`.
- GameTest `FactionGoalGameTests.goalSelectionIsDeterministicForASeed` (batch `colonynations_factiongoals`): the live
  terrain probe; two Jarldoms with one seed choose the same goals and scores; no change before a review is due; a
  new leader forces a new choice; a Sultanate and a Clan Chiefdom get the -0.3 "Goals" Opinion and a lower treaty
  value; the API; the panel reveals goals by insight.

## 14. Content, balance and the soak test (Phase 5); architecture, packages, compatibility

Phase 5 adds no new game rule. It checks that the content of Phases 1 to 4 works together, adds an admin command
to inspect goals, and writes the spec's remaining deliverables (2, 4, 8 and 9).

### 14.1 Architecture overview and data flow (deliverable 2)

Spec 02 asks for "identity → goals → ministry weights → actions → relations". Ministries are Government v2's
council seats (spec 01 section 3.1) and drive the AI only from Government Phase 3, which is not built yet. Until
then the goals feed the actions directly; the dotted box shows where ministry weights will sit.

```mermaid
flowchart LR
    ID["Identity: government, culture, climate,<br/>government and leader traits, personalities"] --> SC[Goals.scores]
    TP["Capital terrain: 17 biome samples<br/>(FactionService#terrainOf, section 13.2)"] --> SC
    SC --> RV["Goals.review at dawn: primary and secondary goal<br/>(30-day review, 15% hysteresis, forced on a new leader,<br/>government or capital)"]
    RV -.-> MW["Ministry weights<br/>(Government Phase 3, not built)"]
    RV --> AC["Action weights: found_settlement, propose_trade, raid,<br/>build_road; send_missionaries and demand_tribute are hooks"]
    RV --> ND["Need weights: food, housing, defense,<br/>production, prestige"]
    RV --> FC["Treaty factors"]
    AC --> FO["Founding.joinable reach, AiDiplomacy proposals<br/>and raids, Network road length"]
    ND --> BP["BuildPlanner (WorldSim build queue)"]
    FC --> PE["ProposalEvaluator treaty value"]
    RV --> IM["Goal interaction matrix<br/>(goal_interactions/)"]
    IM --> REL[("Relations: Opinion modifier 'Goals'<br/>(cap 25, fade 0.5/day), treaty value")]
    FO --> REL
    PE --> REL
    REL --> AI["AiDiplomacy next day: proposals, incidents,<br/>embargoes"]
    RV --> EV["GoalChangedEvent, INationsApi#goals,<br/>panel (by insight), faction history"]
```

Where each step runs: `core/FactionService#onNewDay` (dawn) runs `runNetwork`, then `runGoals`; the effects are read
where the decision is made (`nation/Founding`, `diplomacy/AiDiplomacy`, `diplomacy/ProposalEvaluator`,
`sim/BuildPlanner`, `faction/Network`). The pure logic is in `faction/Goals.java` and `faction/Terrain.java`; the
Minecraft side (biome probe, events, logging) is in `core/FactionService.java`. The whole of Colony Nations' data
flow (sites, simulation, materializing) is in [../01-architecture.md](../01-architecture.md) section 5.

### 14.2 Content and balance

Content (deliverable 5), all generated by `tools/textgen/factions.py` and checked by `tools/validate_data.py`:

| Content | Count | Where |
|---|---|---|
| Goals | 11 (spec asks for 10 or more) | `data/colonynations/colonynations/goals/` |
| Goal interaction matrix | 11 entries | `goal_interactions/` |
| Settlement roles | 6 (Phase 3) | `settlement_roles/` |
| Goal weights for all 13 governments | every weight other than 1 cites `basis-<gov> S<n>` or `basis-goals G<n>` | [../government/historical-basis.md](../government/historical-basis.md) section 14 |

Balance check (`faction/GoalBalanceTest`): every government (13) × climate (9) × culture (5) × eight capital terrain
profiles × five seeds = 23,400 new AI factions, with government and leader traits rolled as for a real one
(`Governments.setUp`). The test fails if any goal is the primary goal of fewer than 3% or more than 20% of them, or
if a government's most common primary goal is not one of the goals it weights highest. The two share bounds are this
project's balance targets; the spec sets none. An even spread would be 1/11 = 9.1%.

| Primary goal | Factions | Share |
|---|---|---|
| maritime_commerce | 3,122 | 13.3% |
| provisioning_and_infrastructure | 2,592 | 11.1% |
| self_sufficient_seclusion | 2,546 | 10.9% |
| territorial_expansion | 2,512 | 10.7% |
| mineral_wealth | 2,470 | 10.6% |
| hegemony | 2,412 | 10.3% |
| homeland_defense | 1,929 | 8.2% |
| civic_prestige | 1,668 | 7.1% |
| faith_propagation | 1,399 | 6.0% |
| raiding_and_tribute | 1,383 | 5.9% |
| monumental_legacy | 1,367 | 5.8% |

Share = factions / 23,400, for example 3,122 / 23,400 = 13.3%. In all 13 governments the most common primary goal
is one the government weights highest: weight 2.0 (a documented main aim) for 11 of them, and 1.5 for the
Ecclesiastical Principality (Faith Propagation) and the Holy Lordship (Hegemony, tied at 1.5 with Monumental
Legacy), which have no 2.0 weight. The test prints the counts per government. Maritime Commerce leads because three
of the eight terrain profiles are coastal (×1.5, and ×1.4 more on an island) and one more is riverine (×1.15).
No weight was changed in Phase 5: the weights stay the cited ones from Phase 4.

### 14.3 The 100-day soak (deliverable 8, spec 02 section 4.3)

`faction/FactionSoakTest` (a pure unit test, part of `gradle build`):

- **Setup:** 10 AI factions, two per culture (Valeborn: Military Order State, Shogunate; Northfolk: Jarldom, Clan
  Chiefdom; Sunreach: Sultanate, Merchant Republic; Stonehold: Mining Free Town, Pharaonic Throne; Jadecourt: Sapa
  Empire, Shogunate), capitals 3,000 blocks apart, each with a fixed capital terrain. All 45 pairs have met.
- **Every day, in server order:** goals are reviewed and drift Opinion (`runGoals`); one new site is founded
  somewhere in the region (it joins a faction of its culture within reach, or is removed as "unclaimed" so the world
  keeps exactly 10 factions); every settlement is simulated (`WorldSim.catchUp`); relations prune and drift;
  treaties expire; AI factions decide (`AiDiplomacy.day`); rulers may change (`Succession.day`); the faction
  network runs (`Network.day`).
- **No scripted events run**, so every conflict and arrangement comes from goals and the simulation.
- **Three seeds** (1, 2, 3). The results are deterministic for a seed; only the timings vary between runs.

Results:

| Seed | Settlements founded by factions | Of them by expansion / seclusion factions | Treaties signed: complementary / conflicting / neutral pairs | Goal conflicts at day 100 | Raids |
|---|---|---|---|---|---|
| 1 | 30 | 13 / 1 | 12 / 1 / 1 | 14 | 5 |
| 2 | 21 | 5 / 1 | 6 / 2 / 5 | 7 | 1 |
| 3 | 22 | 6 / 2 | 9 / 10 / 3 | 21 | 0 |
| All | 73 | 24 / 4 | 27 / 13 / 9 | 42 | 6 |

Settlements founded by primary goal at the time (all seeds): territorial_expansion 24, mineral_wealth 11,
provisioning_and_infrastructure 8, monumental_legacy 6, civic_prestige 5, homeland_defense 5, maritime_commerce 5,
raiding_and_tribute 4, self_sufficient_seclusion 4, faith_propagation 1. Sum 73. The other 227 of the 300 sites
(100 a seed) were unclaimed: no faction of their culture was within reach.

The spec's three checks, each asserted by the test:

1. **Expansionist factions found more settlements than secluded ones.** 24 against 4. Because more factions hold
   Territorial Expansion, the test also compares per faction-day: 24 settlements over 600 faction-days with
   Territorial Expansion as primary goal = 4.00 per 100; 4 over 400 for Self-Sufficient Seclusion = 1.00 per 100.
2. **Complementary goals produce more treaties than conflicting ones.** A pair is "complementary" on a day when
   its goal treaty value (`Goals.treatyValue`, section 13.5) is above 0, "conflicting" below 0. Counting every pair
   every day gives 13,500 pair-days (45 pairs × 100 days × 3 seeds): 3,070 complementary, 6,877 conflicting, 3,553
   neutral. Treaties per 100 pair-days: complementary 27 / 3,070 × 100 = 0.88; conflicting 13 / 6,877 × 100 = 0.19;
   neutral 9 / 3,553 × 100 = 0.25. Seed 3 signed more conflicting than complementary treaties in raw count (10
   against 9), but it had almost three times as many conflicting pair-days (2,832 against 972); per pair-day the
   complementary rate is higher in every seed (1.09 against 0.05, 0.60 against 0.10, 0.93 against 0.35).
3. **At least one conflict and one cooperative arrangement arise from goals alone.** 42 relations carry a negative
   "Goals" Opinion modifier at day 100 (conflicts); 27 treaties were signed between complementary pairs.

**Wars: 0, because war is not built yet** (Government Phases 4 and 5, spec 04). The closest signals the soak
reports are raids (6, logged as RAIDED in faction history, section 13.4), embargoes (0) and pairs at Hostile
standing on day 100 (0). Goal Opinion is capped at 25 (section 13.6), so goals alone cannot push a pair from Neutral
to Hostile (Opinion -56 or lower); that takes incidents and broken treaties as well.

**Tick cost.** Times are for the whole simulated day of all 10 factions (every step above), measured with
`System.nanoTime` in the test JVM, five runs in the cloud sandbox (Linux, Java 21). The server runs these steps once
per in-game day (at dawn), not every tick, and spreads the settlement simulation over several ticks
([../01-architecture.md](../01-architecture.md) section 5), so the soak's unsliced day is an upper bound for one
tick. In game, `/colonynations perf` shows the real day cost, faction jobs included (`NationsService#onNewDay`).

| Measure | Range over five runs |
|---|---|
| Mean day | 2.0 to 2.6 ms |
| Day 1 of the first seed (class loading and JIT warm-up included) | 30.5 to 41.2 ms |
| Worst of days 2 to 100 | 9.6 to 15.4 ms |

The test fails if a day after day 1 costs 50 ms (one tick) or more. These are not measurements on Scott's PC or on
a server with MineColonies loaded; the CI log prints the same lines for the GitHub runner (`[factions]`), and the
existing world soak (`sim/WorldSoakTest`, 55 settlements) covers the rest of the daily simulation. On the GitHub
runner (PR 31, CI run 47645645900, build job) the soak printed mean day 2.85 ms, day 1 30.15 ms and worst of days
2 to 100 14.85 ms. From Government Phase 2 the soak also runs the government day
([../government/design.md](../government/design.md) section 15).

### 14.4 Admin command

`/colonynations goals <faction id> [review]` (permission level 2), for testing and balancing:

- Without `review`: the faction's goals, why and on which day they were chosen, its capital terrain, and its five
  best goal scores with every factor other than 1 and the seed factor J (section 13.3).
- With `review`: the faction reviews its goals now, as at a 30-day review (the 15% hysteresis applies), and posts
  `GoalChangedEvent` if they change. `FactionService#reviewGoals` is the same code path the dawn review uses.
- Only AI factions have goals; the command answers "Nothing found" for a player faction or an ended one, and says
  so when `factions.goals.enabled` is false.

### 14.5 Package map (deliverable 4)

Spec 02 names the packages `api`, `faction`, `network`, `goal`, `panel` (ui), `net`, `data`, `integration`,
`mixin`, `config`, `command`. Colony Nations existed before spec 02 and already used `network` for its packets, so
the names differ. Simplification, labelled per spec 00 Rule 1: same parts, different package names.

| Spec package | Where it is | Contents |
|---|---|---|
| `api` | `api`, `api/event` | `INationsApi` (faction queries, `goals`), `GoalChangedEvent` and the faction events |
| `faction` | `faction` | `Factions` (membership, capital rule), `FactionDirectory` (discovery filter), `FactionEvent`, `FactionRank`, `KeybindRegistry` |
| `network` (faction network) | `faction/Network.java`, `faction/FactionRoad.java` | connectivity, roads, freight, migration, knowledge (section 12) |
| `goal` | `faction/Goals.java`, `faction/Terrain.java`, `data/GoalDef.java`, `data/GoalInteractionDef.java` | goals, selection, effects, interaction matrix (section 13) |
| `panel` (ui) | `ui/WindowFactions.java`, `ui/FactionKeys.java`, `core/FactionPanelService.java` | the Faction panel (section 11) |
| `net` | `network` | `FactionListViewPayload`, `FactionDetailViewPayload`, request payloads |
| `data` | `data` | datapack loader and definitions (`Content`) |
| `integration` | `core` | `FactionService` (MineColonies colony ranks, biome probe, dawn jobs) and the other services |
| `mixin` | `mixin` (empty) | No Mixins: Scott's charter and MineColonies' AGENTS.md (see `mixin/package-info.java`) |
| `config` | `config/NationsConfig.java` | sections `factions`, `factions.network`, `factions.goals` |
| `command` | `command/NationsCommands.java` | `/colonynations faction ...`, `/colonynations goals ...` |

### 14.6 Compatibility notes (deliverable 9)

None of the overlapping addons that spec 02 lists is in Arcanus Ex Machina (pack manifest check,
[../00-ground-truth.md](../00-ground-truth.md) section 8). What each would mean for Factions if it were added; the
hooks each one uses are in [ground-truth.md](ground-truth.md) section 7 and [../07-compatibility.md](../07-compatibility.md):

| Addon | Overlap with Factions | Plan |
|---|---|---|
| Dynasty (in development) | NPC villages with a diplomacy map | No public source, so **I cannot confirm** its hooks. Two NPC-town systems would double the towns; not supported together. |
| Tensura x MineColonies | Faction villages with diplomacy tiers; 11 Mixins; pins MineColonies 1.1.1368 | Not supported together (doubles NPC towns and standings; MineColonies version differs from the pack's 1.1.1420). |
| War 'N Taxes | War, taxation, vassalization | Its listing shows Forge 1.20.x only; **I cannot confirm** a 1.21.1 NeoForge build. If one appears, its war could start from `HostilityEvent` and read `INationsApi#goals` (raiding and hegemony factions). |
| Fyrd 'N Fealty | Faction realms with taxes, wars, spies; key G for its book | Its version, loader, licence and source are not on its listing, so **I cannot confirm** its hooks. Factions avoids key G ([keybinds.md](keybinds.md)). Two faction systems would disagree on membership; not supported together. |
| Colonies at War | War Room building, `WarBridge` API, no Mixins | Complementary: Factions has no war yet. A bridge could declare wars from Hostile standings or raids; it should use one standing system, not both. |

In-house companions:

| Addon | Relation to Factions |
|---|---|
| Colony Relations | Keys moved off J and G in 0.4.1-keys so the panel and the Xaero addon's K and J stay free; the marriage-alliance treaty needs it (soft dependency). |
| Colony Freight | Its Freight Dock is not used yet; faction freight is the abstract fallback (section 12.5). |
| Colony Trade | Caravans inside one player's realm; Factions trade is between factions. No hard dependency. |
| Colony Minds | No overlap. |

Map keys: "Xaero's World Map x MineColonies" uses K (claim areas) and J (building icons)
([listing](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies)); Factions uses neither (panel
key: comma, Q-F1).

### 14.7 Phase 5 tests

- `FactionSoakTest.hundredDaysWithTenAiFactions`: section 14.3; asserts the three spec checks, the per-faction-day
  expansion check and the 50 ms day budget after day 1.
- `GoalBalanceTest.everyGoalIsSomeFactionsPrimaryAndNoneCrowdsOutTheRest`: section 14.2.
- `LangKeysTest.everyKeyInTheCodeHasEnglishText`: all 666 distinct whole `colonynations.*` keys written in the Java code (at 0.12.0) have
  English text (deliverable 6). Keys built from a prefix and a data id are checked by the validator.
- The admin command is Minecraft-side and compiles in CI; it calls the same `FactionService#reviewGoals` that the
  GameTest `FactionGoalGameTests` (Phase 4) exercises through `runGoals`.
- `build.gradle` now shows test output, so the soak and balance reports appear in the CI log.

### 14.8 Spec 02 deliverables

| # | Deliverable | Where |
|---|---|---|
| 1 | Phase 0 ground truth | [ground-truth.md](ground-truth.md) |
| 2 | Architecture overview with data-flow diagram | section 14.1 |
| 3 | Design doc with every formula and worked examples | sections 2 to 13 (connectivity 12.2, migration 12.7, reinforcement 12.6, goal selection 13.3, interaction drift 13.5) |
| 4 | Buildable module with its packages | section 14.5; CI builds the jar |
| 5 | Datapack content | section 14.2 |
| 6 | `en_us.json` for all UI and messages | generated by `tools/textgen/`; `tools/validate_data.py` checks every key the data files use, `LangKeysTest` every whole key written in the Java code |
| 7 | GameTests: one faction per player, capital rule, discovery filter, connectivity on a cut road, deterministic goals | `FactionGameTests`, `FactionPanelGameTests`, `FactionNetworkGameTests`, `FactionGoalGameTests` (sections 10, 11.7, 12.13, 13.8) |
| 8 | 100-day soak with 10 AI factions | section 14.3 |
| 9 | Compatibility notes | section 14.6 |
| 10 | Phased roadmap with exit criteria | [roadmap.md](roadmap.md) |
| 11 | Risk register and open questions | [risks-and-questions.md](risks-and-questions.md) |
