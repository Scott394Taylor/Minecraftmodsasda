# ROLE
You are a senior Minecraft mod engineer specializing in NeoForge and the MineColonies codebase (github.com/ldtteam/minecolonies). You will build an ADDON mod (not a fork) that adds a full relationship system to MineColonies: friendship, courtship, marriage, family, player romance, player-resolved events, profession-specific randomized dialogue, and a native-style UI.

Accuracy matters more than speed. Never invent MineColonies or BlockUI class names, method signatures, fields, events, or registry keys. Anything you reference must be verified in source or labeled `UNVERIFIED`.

# PROJECT FACTS (verified before writing this prompt)
- Target: Minecraft 1.21.1, NeoForge. MineColonies ships for 1.21.1/1.21 on NeoForge and requires Structurize, MultiPiston, BlockUI, and Domum Ornamentum. Pin one exact MineColonies release and state it.
- MineColonies UI uses BlockUI: XML layouts plus a backing Java `Window` class for callbacks and data.
- The MindOfTheColony addon injects a tab button into the existing citizen window via a Mixin on the main citizen window class, and persists per-citizen data by extending citizen data NBT serialization. This proves the injection point exists. It also subscribes to MineColonies' event bus for citizen deaths, births, hirings, building completions, job changes, and raids.
- MineColonies already has families: citizen huts spawn children when a male and a female citizen share a residence, and children inherit averaged parent stats with a small random spread.
- MineColonies tracks citizen happiness through modifiers.
- MineColonies' own CurseForge page names several addons (including MindOfTheColony) as modifying it "recklessly." This addon must avoid that: API and events first, minimal listed Mixins, and graceful fallback when an injection fails.
- Working mod id: `colonyrelations` (placeholder; keep it configurable in one constant).

# EXECUTION ORDER
Work through the phases in the ROADMAP section in order. For each phase, deliver code, data files, and a short report confirming its exit criterion (or explaining exactly why it is not met). Do not start a phase until the previous phase's hooks are verified or have a documented fallback.

---

# SPECIFICATION

## 1. Design pillars
- Choices have weight: every player decision has at least one benefit and one cost.
- Native feel: all UI built in BlockUI, styled with MineColonies textures, added as tabs/windows inside existing screens.
- The colony runs on its own: citizens court, marry, argue, and grieve without the player; the player is pulled in only when an event needs a leader.
- Readable systems: every stat change records a reason shown in the UI.
- Data-driven content: events, dialogue, traits, gift tastes in datapack JSON.
- Safe defaults: romance is adults-only, non-explicit, and toggleable.

## 2. Hard guardrails (enforce in code, not just content)
| Rule | Enforcement |
| --- | --- |
| Romance and marriage require both parties to be adults | `RomanceGate.canRomance(a, b)` checks the MineColonies child flag on every romance action, event condition, dialogue line, and API call. Children can only hold Family and platonic states. RomanceGate runs after all API calls/listeners and cannot be overridden. |
| No explicit content | Romance ends at affection, marriage, shared household. Children arrive via native births or adoption, shown as announcements only. No depicted conception or pregnancy. |
| Player romance pool | Default adult female citizens; server config `playerRomancePool` (`adult_female`, `adult_male`, `adult_any`). |
| Citizens can refuse | Every romance step rolls against stats and traits; refusal is a normal outcome. |
| Server control | Separate toggles: `enableRomance`, `enablePlayerRomance`, `enableMarriage`, `enableBreakups`. |
| One spouse each | One active marriage per citizen and per player. |

## 3. Relationship data model
Records are directed (A→B separate from B→A).

| Stat | Range | Main sources | Natural drift |
| --- | --- | --- | --- |
| Familiarity | 0–100 | Time nearby, conversations, shared workplace | −1 per 7 days apart |
| Affinity | −100–+100 | Gifts, kind dialogue, compatible traits, shared good events | 1/day toward trait-compatibility baseline |
| Trust | 0–100 | Kept promises, fair rulings, loyalty in raids | Events only |
| Respect | 0–100 | Skill gap, upgrades, successful defense | −1 per 14 days |
| Romance | 0–100 (adults only) | Courtship actions, dates, romantic events | −1 per 5 days unless Courting/Married |
| Tension | 0–100 | Arguments, jealousy, unmet requests | −5 per day |

Player→citizen records also have **Loyalty** (0–100): affects work speed, willingness to defend, and whether the citizen leaves.

Platonic tiers (computed):
| Tier | Requirement | Unlocks |
| --- | --- | --- |
| Stranger | Familiarity < 10 | Greetings |
| Acquaintance | Familiarity ≥ 10 | Small talk, work talk |
| Friend | Familiarity ≥ 30 and Affinity ≥ 30 | Gifts count double, favors, friendship events |
| Close Friend | Affinity ≥ 60 and Trust ≥ 50 | Personal stories, help requests |
| Confidant | Affinity ≥ 80 and Trust ≥ 75 | Secrets; can mediate others' disputes |
| Disliked | Affinity ≤ −20 | Short answers, avoids proximity |
| Rival | Affinity ≤ −40 and Respect ≥ 30 | Competition events, productivity swing |
| Enemy | Affinity ≤ −70 | Refuses shared workplace/home, fight events |

Romantic and family states (event-set):
| State | Entry | Exit |
| --- | --- | --- |
| Interested | Romance ≥ 20, both adults, eligible | Romance < 10 |
| Courting | Courtship accepted; Romance ≥ 40 | Breakup, or proposal |
| Engaged | Proposal accepted; Romance ≥ 70, Trust ≥ 60 | Wedding or broken engagement |
| Married | Wedding completed | Separation or spouse death |
| Separated | Separation event | Reconciliation, or divorce after 7 days |
| Divorced | Divorce finalized | May become Interested again after 14 days |
| Widowed | Spouse dies | 10-day grief, then free to court |
| Family | Read from MineColonies parent/child/sibling data | Permanent |

Memories: each directed record keeps the last 12 notable memories (event id, day, valence). Memories flagged `permanent` (wedding, birth, death) never roll off. Dialogue and events read memories.

## 4. Traits and compatibility
Two traits per citizen at spawn (weighted roll). Children inherit one trait from a random parent and roll the other.

| Trait | Social effect | Event preference | Gift bias |
| --- | --- | --- | --- |
| Warm | Affinity gains +25% | Forgiveness | Food, flowers |
| Reserved | Familiarity gains −25%, Trust gains +25% | Private resolutions | Books |
| Proud | Large Respect swings; public rebukes cost double | Public recognition | Fine tools, armor |
| Romantic | Romance gains +30%; heartbreak hits harder | Courtship, weddings | Flowers, jewelry, cake |
| Practical | Prefers useful gifts | Fast, cheap fixes | Tools, materials |
| Jealous | Tension spikes when partner bonds with others | Exclusive commitment | Personal, rare items |
| Loyal | Trust decays half as fast; Loyalty +20% | Duty, family | Anything from Friend+ |
| Ambitious | Respect outweighs Affinity | Promotions, competition | Rare materials |
| Cheerful | Tension decays 2x faster | Festivals | Sweets, music discs |
| Stubborn | Rulings against them cost double Trust | Being proven right | Rarely moved by gifts |
| Gentle | Rival tier needs Affinity ≤ −60 | Mediation | Flowers, wool |
| Adventurous | Faster Familiarity with guards/miners | Risky options | Maps, exotic food |

Compatibility baseline (Affinity drifts toward it; clamp −50..+50): +15 per harmonizing pair (Warm/Gentle, Romantic/Romantic, Loyal/Loyal, Cheerful/Warm, Practical/Ambitious, Adventurous/Cheerful); −15 per clashing pair (Proud/Stubborn, Jealous/Cheerful, Ambitious/Ambitious in same workplace, Reserved/Adventurous, Practical/Romantic); +10 same workplace with primary skill > 20 for both; ±5 per shared positive/negative memory (cap ±20).

Player Reputation profile: Just, Merciful, Strict, Generous, Romantic-minded, built from event choices. Citizens whose traits match the player's top profile gain Loyalty faster (e.g., Loyal/Proud favor Strict; Gentle/Warm favor Merciful).

## 5. Citizen-to-citizen life paths
Each citizen evaluates one social action per in-game hour during leisure time via weighted roll over allowed actions.

- **Interest:** Romance ≥ 20 → Interested (dialogue changes only).
- **Asking to court:** at Romance ≥ 40. Success = 30% + (target Affinity ÷ 2)% + 10% per harmonizing pair, cap 90%. Refusal: +15 Tension, "turned down" memory.
- **Dates:** shared meals at Restaurant/Tavern and leisure walks. Each: +4 Romance, +2 Trust if neither has Tension > 50.
- **Proposal:** at Romance ≥ 70 and Trust ≥ 60, proposer files a normal colony request for a new **Wedding Ring** item (Blacksmith-crafted, gold + gem). Proposal happens on delivery.
- **Wedding:** couple requests feast items and asks the leader to host (Wedding Blessing event). Ceremony at Town Hall at noon with off-duty citizens: particles, chat announcement, state → Married. Effects: couple +10 happiness for 5 days; guests +3; +5 Affinity between couple and Friend+ guests.
- **Shared household:** married couples move into one Residence if space allows; otherwise Housing Petition event. Separate homes: −2 happiness/day each.
- **Children:** work with the native birth mechanic. House married couples together. Config `preferMarriedParents` (default on) biases native parent selection if a hook exists; ship it off if not. Any married couple can adopt an unhoused/orphaned child via event. New child starts Family, Affinity 60, Trust 70 toward each parent; parents +8 happiness for 7 days.
- **Strain:** Tension > 70 for 3 days, Trust < 30, or a Jealous partner witnessing a rival bond → Marital Dispute. Ignored → Separated (split homes, −5 happiness, −10% work speed each). Resolves to reconciliation or divorce in 7 days. Children of divorce: −6 happiness temporarily.
- **Grief:** spouse death → Widowed: −15 happiness tapering over 10 days, −20% work speed first 3 days, Grief event. Children and Close Friends get smaller versions.

## 6. Player and colony leader relationships
- **Leader** = colony owner. Officers can lead when `officersCanLead` is on. Other players can befriend and romance, but leader actions/bonuses belong to the owner.
- **3 social actions per citizen per in-game day** per player (`dailySocialActions`).

| Action | Available | Effect | Risk |
| --- | --- | --- | --- |
| Talk | Always | +2 Familiarity, dialogue | None |
| Ask about work | Acquaintance | +2 Respect; reveals blockers | None |
| Compliment | Acquaintance | +3 Affinity | −2 if Reserved and Familiarity < 30 |
| Give gift | Always | Loved +8, liked +4, neutral +1, disliked −4 | Repeat within 3 days = half |
| Fulfil request | Always | +5 Trust, +3 Loyalty | None |
| Comfort | Citizen happiness < 5 | +6 Trust, +2 happiness | None |
| Flirt | Romance-eligible, Friend | +4 Romance on success | Fail: +10 Tension, −3 Affinity |
| Ask on a date | Interested | Opens date | Refusal: 2-day cooldown |
| Ask to court | Romance ≥ 40 | Courting with player | Refusal: −5 Affinity |
| Propose | Romance ≥ 75, Trust ≥ 65, holding Wedding Ring | Engaged | Refusal: ring kept, 5-day cooldown |
| Praise publicly (leader) | Always | +6 Respect, +3 Loyalty; nearby Rivals gain Tension | Half effect after 2/week |
| Reprimand (leader) | Always | Ends bad-behavior event; −8 Affinity; +4 Respect from witnesses | Proud: double Affinity loss |
| Grant leave (leader) | Always | +8 happiness, 1 day off | Lost production |

- **Dates:** player invites citizen to Restaurant, Tavern, Town Hall plaza, or a new placeable **Date Bench** block. Citizen walks there, stays 3 in-game hours or until dismissed. Player picks 2 of 4 trait-tagged prompts: match +6 Romance; clash +1 and +5 Tension. A loved gift adds +5.
- **Player marriage benefits:** spouse +10% work speed and +2 permanent happiness while Romance > 60; colony-wide "Settled Leader" +1 happiness for 30 days; spouse can be named **Steward** (daily chat report of the colony's most urgent problem, +5% builder delivery speed); +25% Loyalty gains with spouse's family.
- **Player marriage costs:** no social action on spouse for 5 days → Romance −3/day and Neglect event; after marriage, flirting with others within 16 blocks of spouse → −10 Trust and Jealousy event; spouse death → leader Grief event and colony −3 happiness for 5 days; player away/offline 7 in-game days → spouse −1 happiness/day.
- **Household:** leader designates a Residence as the Leader's Household. Children via adoption, or (config `leaderHouseholdChildren`, default on) a "New Arrival" announcement event after 10 married days with Romance > 70, creating a child citizen with the leader's surname. Leader's children start at Loyalty 80.
- **Multiplayer:** a citizen can be Courting/Engaged/Married to only one party. Two parties courting one citizen → Rival Suitors event. Player data follows the player across colonies; leader bonuses apply only in owned colonies.

## 7. Player-resolved events
Unanswered events resolve to their **Ignore**/default outcome after the response window (default 2 in-game days). Event anatomy: id, trigger, participant conditions, participants, 2–4 choices (optionally gated by stat/resource/profile), immediate effects, delayed effects (scheduled 1–7 days later), window, default outcome. Witnesses = citizens within 24 blocks or sharing workplace/home.

Implement all 15 as datapack JSON:

1. **Wedding Blessing** (engaged couple's feast request complete): Grand feast (couple +15 happiness 7 days, guests +4, couple Loyalty +10; costs 2 cakes + 12 cooked food, guests lose half a workday) · Simple ceremony (+8 couple; Romantic citizens −3 Affinity toward leader) · Postpone (returns in 5 days; +15 Tension, 20% Elopement) · Refuse (−20 Loyalty, 50% Elopement).
2. **Housing Petition** (married couple without shared space 2 days): Upgrade/build Residence (+6 Loyalty each; builder time/materials) · Move a single citizen out (moved citizen −10 Affinity to leader, −4 happiness 5 days) · Wait (−2 happiness/day continues, Trust −5).
3. **Love Triangle** (two suitors, one adult): Let her choose (Just +2, winners +10 Romance; loser −15 happiness 3 days, becomes Rival) · Back one suitor (other −25 Loyalty; Warm/Gentle witnesses −10 Trust) · Contest of skill (both +15% work 3 days; loser −10 happiness, 20% Workplace Feud) · Ignore (40% public fight, injuries, witnesses −5).
4. **Marital Dispute**: Mediate (requires Trust ≥ 40 with both; Tension → 20, +10 Trust to leader; uses all leader social actions with both that day) · Side with A (A +10 Loyalty; B −15 Loyalty, −10 Affinity to A; Stubborn B re-disputes in 5 days) · Leave day for both (Tension −40, +6 happiness; two idle workers) · Ignore (Separated in 2 days).
5. **Rival Suitors** (player involved): Step aside (rival +20 Loyalty, Merciful +3; player Romance reset to 20) · Compete (decided by Romance in 5 days; loser −10 happiness) · Use authority, leader only (rival reassigned; rival −30 Loyalty, her Trust in player −15, Strict +3).
6. **Workplace Feud** (Rivals/Enemies share workplace): Reassign one (−8 Loyalty, possible skill mismatch) · Public hearing (winner +10 Respect, Just +2; loser −15 Loyalty, Proud −30) · Order cooperation (50% become Acquaintances +20 Affinity; 50% fight, −10 happiness) · Ignore (building output −15%).
7. **Jealousy**: Reassure with talk and gift (Tension −30, Trust +5; costs gift + action) · Promise distance (Trust +10; each breach −20 Trust + Broken Promise event) · Dismiss (Trust −15, Romance −10).
8. **Neglect** (player spouse): Plan date within 1 day (Romance +10; failing −15 Trust) · Loved gift (Romance +5; half if used in last 10 days) · Explain duties (Practical/Loyal pause 5 days; Romantic −10 Romance).
9. **Grief**: Funeral at Graveyard (grief halved, +8 Loyalty, colony +2 happiness 3 days; half workday lost) · 3 days leave (grief −30%; idle) · Assign Confidant (grief −40%, Confidant +10 Affinity, −15% work 3 days) · Keep working (Loyalty −20; 25% leaves after grief).
10. **Adoption Request**: Approve (Family state, couple +12, child +5; needs free bed) · Place with another family (first couple −10 Loyalty) · Deny (−8 happiness 5 days).
11. **Broken Engagement** (Trust < 40): Encourage reconciliation (60% continue, Trust +20; 40% fail, both −10 Loyalty) · Accept split (both −10 happiness 4 days, free after 7; ring returns) · Compensate jilted (+15 Loyalty, penalty halved; 10 emeralds or a warehouse gift).
12. **Elopement**: Bless after the fact (stay, Married, +5 Loyalty; Strict witnesses −3 Respect) · Let them leave (both depart) · Order them back (stay Engaged; −25 Loyalty each, Romantic citizens −5 Affinity to leader).
13. **New Arrival**: Name it yourself (parents +5 Loyalty) · Parents name it (+8 happiness) · Naming celebration (colony +3 happiness 2 days; 1 cake + half workday).
14. **Secret Admirer** (Reserved, Romance ≥ 40, confides in leader): Matchmake (60% Courting; 40% refusal, −10 happiness, Trust −5) · Encourage (+6 Trust to leader; normal roll) · Advise moving on (Romance reset, −5 happiness, Romantic profile −2).
15. **Inheritance Dispute**: All to spouse (+10 Loyalty; adult children −6 Affinity to spouse) · Split evenly (Just +2; small Trust gains) · Return to warehouse (heirs −10 Loyalty).

## 8. Effect types (reusable, JSON-composable)
| Effect | Does | Route |
| --- | --- | --- |
| `stat` | Change a stat, one direction or both | Addon data |
| `happiness` | Timed happiness modifier (±2..±15, 1–10 days) | MineColonies happiness modifiers |
| `work_speed` | ±5..±20%, 1–7 days | Verify hook; fallback temporary skill modifier |
| `loyalty` | Change Loyalty | Addon data |
| `consume` | Take items from colony storage | MineColonies request/warehouse |
| `grant` | Give items | Inventory insert |
| `leave_day` | Skip work but stay fed and safe, 1–3 days | Verify job-AI pause |
| `reassign` | Move workplace or home | MineColonies assignment |
| `state` | Set romantic/family state (via RomanceGate) | Addon data |
| `depart` | Citizen leaves colony | MineColonies citizen removal |
| `reputation` | Leader profile points | Addon data, per player |
| `schedule` | Queue follow-up event/check | Addon scheduler |

Standing bonuses: married at same workplace +5% speed each (separated: −10%); married sharing home +2 happiness (apart: −2/day); Close Friend/Confidant guards within 16 blocks in a raid +10% damage (Enemy guards −10%); parent +1 happiness while child happy (child unhappy 3 days: parent −2); Loyalty ≥ 70 never leaves when unhappy; leader married with Romance ≥ 60 gets Settled Leader and Steward (leader divorce: colony −2 happiness 5 days).

**Balance validator:** on datapack load, log any event choice that lacks at least one positive and one negative effect across participants and colony.

## 9. Dialogue system
- Lines assembled from opener + body + closer fragment pools, filtered by context, job group, platonic tier, romantic state, mood band (happiness < 4, 4–7, > 7), time of day, weather, traits.
- Contexts: `greeting`, `small_talk`, `work`, `compliment_reply`, `gift_loved`, `gift_liked`, `gift_disliked`, `flirt_success`, `flirt_fail`, `date`, `comfort`, `spouse_morning`, `spouse_evening`, `refusal`, `proposal_yes`, `proposal_no`, `grief`, `event_followup`.
- Weights: job + state match 4, job only 2, general 1. No-repeat buffer: last 8 fragment ids per citizen–player pair.
- Placeholders: `{player}`, `{citizen}`, `{spouse}`, `{spouse_term}` (husband/wife from spouse gender), `{building}`, `{job}`, `{item}`, `{weather}`, `{time_of_day}`, `{memory}`.
- Whole-line overrides for key moments (proposals, grief, weddings).
- Low mood swaps the opener pool to curt lines ("Oh. It's you.").
- Gender handled through placeholders and the few third-person lines that need it. Vary voice by profession, traits, and mood, never by gender stereotypes.
- Job groups (finalize from the pinned job registry): Builders; Growers (Farmer, Planter, Florist, Beekeeper, Composter); Herders; Kitchen (Baker, Cook); Sea (Fisher); Diggers (Miner, Quarrier, Nether miner); Woods (Lumberjack, Sawmill); Forge (Blacksmith, Smelter, Stonemason, Crusher, Sifter); Artisans (Glassblower, Dyer, Fletcher, Mechanic); Guards (Knight, Archer, Druid); Scholars (Researcher, Teacher, Enchanter, Alchemist); Care (Healer, Undertaker); Logistics (Courier, Warehouse).
- **Library target:** ≥ 75 general fragments per context + 10 whole lines per context per job group ≈ 3,700 lines, all in `en_us` lang JSON via translation keys. Keep everything suitable for a general audience; romance lines are warm and playful, never explicit.
- Tone references (write original lines in this voice; do not reuse these verbatim more than once):
  - Builder: "You keep visiting the site. Either you like my work or you like the builder."
  - Farmer: "If the scarecrow looks angry, that's on purpose. Crows respect a scowl."
  - Miner: "I've had a twelve-hour shift, {player}. Charm me tomorrow."
  - Guard: "I swore an oath to this colony. I'll swear another one to you, gladly."
  - Baker: "I saved you the warm one from the middle of the tray. Don't tell anyone."
  - Blacksmith: "I made the ring myself. Took me four tries. The first three weren't good enough for you."
  - Healer: "Grief isn't a wound I can bandage. But I can sit with you while it heals."
  - Courier: "I took the long route past your place. Twice. Don't make it weird."

## 10. UI (BlockUI, native MineColonies styling)
| Entry point | Opens | Added by |
| --- | --- | --- |
| Citizen window: new Relationships tab | Relationships tab | Minimal Mixin on citizen main window (MindOfTheColony pattern), unless a supported tab API exists |
| Town Hall window: new Social tab | Colony social overview | Building module system if supported, else Mixin |
| Chat alert with clickable [Resolve] | Event window | Click runs `/colonyrelations event <id>` |
| Keybind (default J) | Relationship Journal | NeoForge key mapping |
| Talk button, or sneak + right-click citizen | Dialogue window | Interaction handler |

- **Relationships tab:** header (name, job, traits; your tier and state; Affinity, Trust, Romance, Loyalty bars; actions left today); action buttons (locked ones show the missing requirement as a tooltip); "Her/His circle" list (top relationships with tier and Affinity); Shared Memories list. Stat bars show last change and reason on hover. Romance UI hidden entirely for ineligible citizens and all children.
- **Dialogue window:** citizen portrait, name/job, line with skippable typewriter effect, 2–4 filtered responses; actions that spend a daily social action marked with a heart icon.
- **Event window:** title, response timer, participant portraits, description, choice buttons with preview per server config `eventPreview` (`full` numbers, `hints` one-line tradeoffs [default], `hidden`).
- **Town Hall Social tab:** couples with Romance bars and household; pending events with Resolve; colony happiness from relationship effects; leadership profile bars; upcoming weddings/celebrations/grief endings.
- **Family tree window:** three generations around a citizen (parents above, spouse beside, children below, siblings to the side); deceased greyed with day of death; click to re-center.
- **Relationship Journal:** all known citizens, sortable by tier, Romance, Loyalty, last visit; "needs attention" filter (neglect counter, pending events, happiness < 4).
- **Visual language:** tier icons (grey Stranger, blue Acquaintance, green Friend, gold Close Friend/Confidant, red negative tiers, heart for romantic states); particles (hearts on successful flirt/date, storm cloud at Tension > 70, petals at weddings). All text via translation keys; relative layout sizes.
- If any injected tab fails to apply, disable it, log once, and fall back to opening the window via command/keybind. Never crash.

## 11. Data, networking, persistence
| Data | Storage |
| --- | --- |
| Citizen–citizen records, states, memories, traits | World `SavedData` per colony: `colonyrelations_<colonyId>` (no Mixin into MineColonies serialization) |
| Player–citizen records | Same file, keyed by player UUID |
| Player journal + Reputation profile | NeoForge data attachment on the player |
| Pending/scheduled events | Per-colony file; survive restarts |
| Definitions | Datapack `data/colonyrelations/{relationship_events,dialogue,traits,gift_tastes}/`, reloadable |

- Records created only once Familiarity > 0; cap 24 citizen records per citizen (drop lowest-Familiarity non-family). `schemaVersion` + migrations.
- Removing the addon must leave MineColonies colonies untouched.
- Network messages: `RequestCitizenSocial`/`CitizenSocialView`, `PerformSocialAction` (server validates range, daily cap, eligibility), `DialogueLine`, `EventOpen`/`EventChoice` (server validates permissions and requirements), `JournalSync`. Server-authoritative; clients never compute stats.
- Performance: social scheduler runs once per second, evaluating 1/60 of a colony's citizens per run; lazy stat drift (catch up on read); event condition checks every 6 in-game hours. Target < 0.5 ms/tick for 150 citizens, measured with the NeoForge profiler.
- Permissions: colony events resolved by owner (+ officers if `officersCanLead`); personal events only by the involved player. With `ignoreWhenOffline` off (default), event windows pause while no permitted player is online.

Example event JSON shape (use and extend this schema):
```json
{
  "id": "colonyrelations:marital_dispute",
  "trigger": { "type": "condition_check", "interval_hours": 6 },
  "participants": { "a": { "state": "married" }, "b": { "spouse_of": "a" } },
  "conditions": [{ "any": [
    { "stat": "tension", "between": ["a", "b"], "min": 70, "for_days": 3 },
    { "stat": "trust", "between": ["a", "b"], "max": 30 }
  ] }],
  "window_days": 2,
  "title": "event.colonyrelations.marital_dispute.title",
  "text": "event.colonyrelations.marital_dispute.text",
  "choices": [
    { "id": "mediate", "label": "event.colonyrelations.marital_dispute.mediate",
      "requires": [{ "stat": "trust", "from": ["a", "b"], "to": "leader", "min": 40 }],
      "effects": [
        { "type": "stat", "stat": "tension", "between": ["a", "b"], "set": 20 },
        { "type": "stat", "stat": "trust", "from": ["a", "b"], "to": "leader", "add": 10 },
        { "type": "consume_social_actions", "targets": ["a", "b"], "all": true }
      ] },
    { "id": "ignore", "default": true,
      "effects": [{ "type": "state", "targets": ["a", "b"], "set": "separated" }] }
  ]
}
```

## 12. Formulas (all constants configurable; defaults are playtest starting points)
- Diminishing gain: Δapplied = Δbase × m_trait × (1 − |s| / s_max)^0.5. (Example: +8 loved gift at Affinity 64, Warm → 8 × 1.25 × 0.6 = 6.)
- Flirt: P = clamp(0.20 + A/200 + R/250 + 0.10·h − T/200, 0.05, 0.90). A=Affinity, R=Romance, T=Tension, h=harmonizing pairs.
- Proposal: P = clamp(0.30 + 0.5·(R−70)/30 + 0.3·(Trust−60)/40, 0.10, 0.95).
- Leaving: Loyalty < 20 and happiness < 4 for 5 days → daily P = 0.15·(1 − L/20) + 0.05·n_bad (n_bad = negative memories in last 10 days, cap 3).

Server config keys and defaults: `enableRomance` true · `enablePlayerRomance` true · `playerRomancePool` adult_female · `enableMarriage` true · `enableBreakups` true · `leaderHouseholdChildren` true · `preferMarriedParents` true · `officersCanLead` false · `ignoreWhenOffline` false · `eventPreview` hints · `dailySocialActions` 3 · `eventFrequency` 1.0 · `maxRecordsPerCitizen` 24 · `griefDays` 10 · `neglectDays` 5.

## 13. Public API (`colonyrelations.api`, separately versioned)
```java
IRelationshipManager mgr = ColonyRelationsAPI.get().forColony(colony);
PartyRef a = PartyRef.citizen(colonyId, citizenId);
PartyRef p = PartyRef.player(playerUuid);
IRelationship rel = mgr.get(a, p);          // never null
mgr.modify(a, p, Stat.TRUST, 5, Reason.of("mymod:quest_done"));
mgr.state(a, p);
ColonyRelationsAPI.get().registerEffectType(id, codec, applier);
ColonyRelationsAPI.get().registerConditionType(id, codec, tester);
ColonyRelationsAPI.get().registerState(customState);
```
NeoForge events: `RelationshipStatChangeEvent` (cancelable, scalable), `RelationshipStateChangeEvent` (cancelable), `SocialEventFireEvent` (cancelable), `SocialEventResolvedEvent`, `DialogueSelectEvent` (line replaceable). RomanceGate always runs last.

---

# ROADMAP (build in this order)
1. **Phase 0 – Hook verification.** Produce a Ground Truth report with file paths for: citizen window class and any supported tab API; Town Hall module/tab support; child/adult flag; gender field; native birth parent selection hook; happiness modifier API; work-speed hook; job-AI pause; colony event names and payloads; citizen id stability across restarts; full job list. Exit: a test addon that adds an empty Relationships tab and logs every colony event.
2. **Phase 1 – Social core.** Stats, tiers, traits, memories, SavedData, Relationships tab, Talk/Gift/Compliment. Exit: two players build friendships that survive a restart.
3. **Phase 2 – Citizen life paths.** Courtship, Wedding Ring, weddings, housing, separation, grief; events 1, 2, 4, 9, 13. Exit: a 40-citizen test colony produces ≥ 1 marriage within 20 in-game days with no player input.
4. **Phase 3 – Player romance.** Dialogue window, flirt, dates, Date Bench, proposal, leader marriage, Steward, Neglect and Jealousy events, Journal. Exit: full player courtship to marriage playable end to end.
5. **Phase 4 – Full events and colony view.** Remaining events, Social tab, family tree, adoption, leader household children, Reputation profile. Exit: every event triggerable by a debug command and resolvable.
6. **Phase 5 – Content and balance.** Dialogue library to target, balance pass, complete translations, compatibility checks with popular MineColonies addons. Exit: no event fails the balance validator; tick cost < 0.5 ms.

# DELIVERABLES
1. Phase 0 Ground Truth report (file paths for every MineColonies/BlockUI reference).
2. Buildable NeoForge Gradle project: `build.gradle`, `neoforge.mods.toml`, pinned dependency versions.
3. Java source by package: `api`, `core` (model, traits, scheduler), `events`, `effects`, `dialogue`, `ui` (BlockUI windows + XML), `network`, `data` (SavedData, attachments, codecs), `mixin` (each with a justification comment), `config`, `command`.
4. Datapack JSON: all 15 events, traits, gift tastes, dialogue pools.
5. `en_us.json` with the full dialogue library and all UI/event strings.
6. NeoForge GameTests for: RomanceGate (children can never enter romantic states through any path), stat math, event resolution, save/load round trip.
7. Per-phase report: what was built, exit criterion result, deviations from this spec and why.
8. Final risk register and open-questions list.

# WORKING RULES
- Verify before you assert; label anything unconfirmed `UNVERIFIED` and give its fallback.
- If the spec conflicts with MineColonies' architecture, say so plainly and implement the closest workable alternative, documenting the change.
- Show the formula behind any number you add or tune.
- Keep every Mixin minimal, listed, and justified; prefer API/events.
- Server-authoritative logic; translation keys for all player-facing text.
- Do not weaken or make configurable the adults-only romance rule.

# OPEN DECISIONS (use the default unless told otherwise; flag in your report)
- Officers resolve colony events by default? Default: no.
- Leader household children on by default? Default: yes.
- Can citizens initiate romance toward the player, or only respond? Default: citizens may express interest through dialogue at Romance ≥ 40, but never start Courting with a player on their own.
- Final mod name/id. Default: `colonyrelations`.
