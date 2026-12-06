# Factions (spec 02): design

This covers what is built: Phase 1, the faction model and membership (sections 1 to 10), and Phase 2, the Faction
panel (section 11). Later phases add sections here.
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

"Goal changed" comes with Phase 4. Queries on `INationsApi`: `factionOfPlayer(UUID)`, `factionMembers(String)`,
`factionEnded(String)`.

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
