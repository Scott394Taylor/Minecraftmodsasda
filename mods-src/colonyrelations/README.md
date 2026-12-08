# Colony Relations (`colonyrelations`)

Friendship, courtship, marriage and family for MineColonies citizens, with player relationships and
player-resolved colony events. Personal build for the Arcanus Ex Machina pack (MC 1.21.1, NeoForge, MineColonies 1.1.1420).

**Status: Phase 4 (full events and colony view), version 0.7.0 (single player: the player resolves every event, dates are saved with the world, the Journal, Social page and family trees are pages of the Realm Ledger's People chapter and the Journal key is retired; 0.6.0 faith from Colony Nations' Religion: a mild compatibility factor, clergy at weddings and funerals; 0.5.0 unfree citizens: Colony Nations' war captives never court, love or marry; 0.4.1 set the default keys Talk = mouse button 4, Journal = Shift + Left Alt).** Built from Scott's spec, phase by phase. See `docs/`.

| Doc | What |
|---|---|
| `docs/00-ground-truth.md` | Phase 0: every MineColonies/BlockUI hook, with file paths, verified in source |
| `docs/01-architecture.md` | Packages, data flow, the no-Mixin rule, how it sits next to Colony Minds |
| `docs/phase-0-report.md` … `docs/phase-4-report.md` | What was built, exit criterion, deviations from the spec |
| `docs/risk-register.md`, `docs/open-questions.md` | Risks and decisions for Scott |

## Playing it (Phase 1)

* Open any citizen's window: the new **heart bookmark** at the top left opens their Relationships tab.
* Stand within 16 blocks of the citizen. You get **3 social actions per citizen per in-game day**: Talk, Work? (ask about work),
  Praise (compliment) and Gift (gives the item in your main hand). Locked buttons explain why on hover; hovering a stat bar shows
  its last change and the reason.
* Citizens get to know coworkers, housemates and neighbours on their own; their strongest ties show under "Their circle".
* `/colonyrelations inspect <citizenId>` prints a citizen's traits and relationships (stand in the colony).
* Ops: `/colonyrelations set <citizenId> <stat> <value>`, `/colonyrelations debug events on|off`, `/colonyrelations debug perf`.

## Playing it (Phase 2)

* Citizens now court, date, get engaged, marry, move in together, quarrel, separate, reconcile or divorce, and grieve on
  their own. Courtships, engagements, weddings and separations are announced in chat (`announceLifeEvents`).
* **Wedding Ring**: emerald over three gold ingots in a crafting table, or ask a Blacksmith. A citizen who wants to propose
  asks the Town Hall for one; a ring in the Town Hall or a warehouse is used. After 2 days without one they propose anyway,
  with less chance of a yes.
* **Decisions for the leader** appear in chat with a clickable **[Resolve]** that opens the event window: Wedding Blessing,
  Housing Petition, Marital Dispute, Grief, New Arrival. Unanswered ones take their default when the time runs out; the
  clock pauses while no leader is online. `/colonyrelations event list` shows what is waiting.
* Ops: `/colonyrelations debug life` (couples and waiting decisions), `debug hours <n>` (the colony lives n hours fast),
  `debug fire <event> <a> [b]`, `debug bond <a> <b> <state>`.
* Server config section `[life]`: `citizenPairing` (OPPOSITE or ANY), `leisureHours`, `ringWaitDays`, `ringRequests`,
  `weddingHour`, `autoHousing`, `announceLifeEvents`.

## Playing it (Phase 3)

* Look at a citizen and press **mouse button 4** (or click **Talk…** on their Relationships tab) to open the dialogue window. Answers
  with a ♥ spend one of your 3 daily social actions with that citizen; locked ones say why on hover.
* **More…** has gifts, "Are you all right?" (comfort, when they are unhappy) and **Romance…**: flirt (they must see you
  as a Friend), ask on a date (they must be Interested), ask to court (Romance 40), propose (Romance 75, Trust 65, a
  Wedding Ring in your hand). By default only adult women can be courted (`playerRomancePool`).
* **Dates**: pick a spot (the nearest **Date Bench**, the tavern, the restaurant, the Town Hall, or right there); the
  citizen walks there; pick 2 of the 4 topics. A topic that suits their traits gives the most Romance. Date Bench recipe:
  a small flower over 3 wooden slabs over 2 sticks.
* After a yes the wedding is the next day at `weddingHour`. Married: keep spending time with your spouse (5 days without
  a social action brings a Neglect decision), don't flirt with others near them (Jealousy), and ask them to be your
  **Steward** for a morning report on the colony.
* The **Relationship Journal** (everyone who knows you, those who need attention first) is the cover of the **People** chapter of Colony Nations' Realm Ledger, with each colony's Social page and every citizen's family tree one click away. Without Colony Nations, type `/colonyrelations journal` (the sortable window with a "needs attention" filter). Its old key, Shift + Left Alt, is retired in 0.7.0.
* Citizens now court by the same rules (Scott's note): they too need a real Wedding Ring to propose; server config
  `ringlessProposals = true` brings back Phase 2's fallback. New server config `[player_romance]`: `dateHours`,
  `jealousyRange`, `awayDays`, `stewardReports`.

## Playing it (Phase 4)

* All 15 events of the spec now come up on their own: Love Triangle, Rival Suitors (when you court someone another
  citizen wants), Workplace Feud, Adoption Request, Broken Engagement, Elopement (after a postponed or refused wedding),
  Secret Admirer and Inheritance Dispute join the earlier ones. Some have 5 choices.
* **Social tab** in the Town Hall (new bookmark), or `/colonyrelations social`: couples with their Romance, decisions
  waiting with Resolve, upcoming weddings and events, your Reputation profile, the colony's relationship moods, your
  household and children who need a home.
* **Family tree**: button on a citizen's Relationships tab, beside each couple on the Social page, or
  `/colonyrelations family <citizenId>`. Click a name to re-centre; relatives who died or left are greyed.
* **Reputation**: your choices build Just, Merciful, Strict, Generous and Romantic points (`/colonyrelations reputation`).
  Citizens whose traits favour your top profile gain Loyalty toward you 20% faster.
* **Leader's Household** (colony owner): stand in a Residence and `/colonyrelations household set`. Your spouse moves
  in; adopt a child there with **Adopt** on the Social page or `/colonyrelations adopt <childId>`; with
  `leaderHouseholdChildren` (default on) a child arrives after 10 married days with Romance above 70. Their surname is
  yours, or `/colonyrelations household surname <word>`.
* Ops: `/colonyrelations debug fire <event> <a> [b] [c]` raises any event with the citizens you name (tab-completion
  lists the events; it says which roles are missing).
* Fixed: citizen marriages no longer undo themselves after the wedding (MineColonies counts a partner as family).

## Safety rules (enforced in code)

* Romance only between two adults who aren't family, and never configurable (`core/RomanceGate.java`, unit-tested over every
  combination of settings). Re-checked on every read, so old saves or other mods can't leave a child in a romantic state.
* Never an unfree citizen (0.5.0): a mod may report citizens who may not court, love or marry over NeoForge IMC (method
  `romance_veto`, a `BiPredicate<IColony, Integer>`, read by `integration/Vetoes`). Colony Nations 0.23.0 and later report
  its war captives (its Factions spec 01 section 1.5). The gate refuses them right after the child check, whatever the
  settings, and the same re-check on every read parts any couple one of them is in. A veto that throws is logged and
  switched off until restart.
* Faith (0.6.0): with Colony Nations' Religion (its design section 23), a shared faith raises the affinity baseline by
  `faithAffinity` (5) and a different faith lowers it a little; nothing is forbidden. Where that faith's clergy
  officiated weddings or funerals in history (Colony Nations' cited data), a clergy worker of the colony's temple leads
  the wedding and the "Hold a funeral" choice, and the chat names them. IMC methods `citizen_faith`, `faith_affinity`,
  `rite_officiant`, read by `integration/Faiths`; config section `faith` (`faithAffinity`, `clergyRites`).
* No Mixins. Its own save file per colony (`<world>/<dimension>/data/colonyrelations_<id>.dat`): removing the mod leaves
  MineColonies' colonies untouched.

## Building

CI only (`.github/workflows/colonyrelations.yml`): validates data, compiles against the pack's exact MineColonies jar via
CurseMaven, runs the unit tests and uploads the jar as the `colonyrelations-jar` artifact. A second job runs the in-game
tests (`src/gametest`, `gradle runGameTestServer`) on a GameTest server with MineColonies.

Dialogue and data files are generated: edit `tools/textgen/lines.py` (lines), `tools/textgen/events.py` (event and life
texts), `tools/textgen/phase3.py` (player romance lines, Neglect and Jealousy, dialogue and Journal strings),
`tools/textgen/phase4.py` (the Phase 4 events, Social, family tree, reputation and household strings) or
`tools/textgen/gen_content.py` (traits, gift tastes, job groups, UI strings), then run
`python3 -I tools/textgen/gen_content.py .` and `python3 -I tools/validate_data.py .`. The event JSON in
`src/main/resources/data/colonyrelations/relationship_events/` is generated too.
