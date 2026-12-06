# Phase 4 report — full events and colony view

**Roadmap:** "Full events and colony view. Remaining events, Social tab, family tree, adoption, leader household
children, Reputation profile."
**Exit criterion:** "every event triggerable by a debug command and resolvable."

**Status: code complete; CI green on 6b19fe3 (run 47614313586): build, 67 of 67 unit tests, and both in-game tests
("All 2 required tests passed"). Not yet played by Scott.**

**Exit criterion: met on CI.** All 16 events were raised through the debug command's path and all 55 of their choices
were answered: 50 applied, the 5 expected ones stayed locked (they need a warehouse or a Residence), and no effect
failed, then or in the 6 colony days after.

## Exit criterion result

`src/gametest/.../EventsGameTests#everyEventFiresAndResolves` (batch `colonyrelations_events`) runs on CI in a GameTest
server with the pack's MineColonies 1.1.1420, BlockUI, Structurize and Domum Ornamentum. It founds a real colony of 20
adults and 2 children far from spawn, owned by a server player that is never shown (`QuietPlayer`). Then, for each of the
16 events the mod ships:

1. it raises the event through the debug command's own path (`EventService#fireByHand`, the code behind
   `/colonyrelations debug fire <event> <a> [b] [c]`), and
2. answers **every choice** of it, one after another, through the event window's own path (`EventService#choose`),
   setting the citizens back to the event's starting point before each choice.

It passes only if every choice was tried, no effect threw (`Effects#failures`), and the only choices that stayed locked
are the five this bare colony cannot unlock (it has no warehouse with cakes, feast food or emeralds and no Residence with
a free bed): Wedding Blessing "Grand feast", New Arrival and Household Arrival "Naming celebration", Broken Engagement
"Compensate", Adoption Request "Approve". The effect behind "Approve" is then run directly.

Checks along the way:

| Step | Checked |
|---|---|
| Debug path | an unknown event gives −1; Love Triangle without its third citizen gives −2 (the command then says which roles are missing) |
| Wedding Blessing → Postpone, Refuse | with the dice fixed to "yes", both raise Elopement |
| Elopement | Order back: still engaged. Bless: married. Let them leave: both leave the colony and the family tree remembers them as "left" |
| Love Triangle → Let them choose | the target courts the suitor they have more Romance for; the other two become Rivals both ways; Just +2 |
| Love Triangle → Back B, Ignore | the target courts B; ignored: the suitors fight and remember it |
| Rival Suitors → Step aside | the player's courtship ends; that citizen's Romance for the player is 20; Merciful +3 |
| Workplace Feud → Order cooperation | made peace: Affinity 20 or more |
| Adoption | the child names both parents (MineColonies' own family data), both parents list the child, the child starts at Trust 70 and Affinity 60 toward each, is marked adopted and leaves the adoptable list |
| Family tree | from the child: both parents above, "adopted" on the child's line; from a parent: spouse beside, child below |
| Broken Engagement | Encourage: still engaged. Accept split: engagement over, both free to court again in exactly 7 days |
| Secret Admirer | Matchmake: courting. Advise moving on: Romance 0 |
| Social page | builds for the leader; lists the couples and the reputation side |
| **F1** (below) | a citizen wedding: MineColonies' partner link is set, MineColonies' `isRelatedTo` says "related", ours says not, and the couple is **still married 6 days later** in both records |
| Defaults | an unanswered Workplace Feud takes its default when the window ends |
| After 6 more days | still no effect failed (the scheduled contest, the 5-day "Compete", defaults) |

What the test does not do, on purpose: the dice behind "chance" effects always say yes (`Effects#useRandom`, test only),
so the 40 % and 50 % branches ("they fight", "reconciliation fails") are only run when an Ignore choice forces them; stats
are set directly where the step is not about earning them (the wedding couple starts where a proposal needs them:
Romance 80, Trust 70; with Trust 0 our own rules raise a Marital Dispute on day 1, which a first run of the test showed).
The leader is never in the player list, so the test turns on `ignoreWhenOffline` to let windows run out. It does not run the client: the Social tab, the family tree
window and the 5-choice event window are only checked by compiling. Those need Scott's eyes in game.

**In-game check for Scott** (creative, a colony you own; ops):

1. Open the Town Hall: a new **Social** bookmark (heart) under MineColonies' own. Or `/colonyrelations social`.
2. Fire any event: `/colonyrelations debug fire colonyrelations:love_triangle <suitorA> <suitorB> <target>` (citizen ids
   from `/colonyrelations debug life` or the citizen window). Tab-completion lists the events. A **[Resolve]** link
   appears in chat; the Social page lists it too.
3. Family tree: the **Family tree** button on a citizen's Relationships tab, beside a couple on the Social page, or
   `/colonyrelations family <citizenId>`. Click a name to re-centre.
4. Leader's Household: stand in a Residence and `/colonyrelations household set`; `/colonyrelations household` shows
   it; adoptable children have an **Adopt** button on the Social page.

## Found while checking: F1, citizen weddings undid themselves

MineColonies' `CitizenData#isRelatedTo` (1.1.1420, `core/colony/CitizenData.java` line 804) counts the **partner** as
family: `siblings.contains(..) || children.contains(..) || partner == data.getId() || parents...`. Phase 2 writes
MineColonies' partner field at the wedding (`preferMarriedParents`, so native births pick the couple). Our romance gate
asked `isRelatedTo` whether two citizens are family, so right after a wedding the gate saw the spouses as family and the
next check removed the marriage. Nothing in Phases 2–3 tested a citizen marriage for longer than the wedding day.

Fix: `core/Kin#related` checks siblings, children and parents (by name, as MineColonies stores them) and **not** the
partner; every family check in this mod uses it (RomanceGate, adoption, Love Triangle, the family tree). The in-game test
above checks both halves: MineColonies' call still says "related", ours does not, and the marriage stands for 6 days.

**For saves from 0.2.0 / 0.3.0:** a citizen marriage that was undone this way stays undone (the couple is back to no
state). They can court again; nothing else was lost.

## What was built

| Spec item | Where |
|---|---|
| Events 3, 5, 6, 10, 11, 12, 14, 15 (Love Triangle, Rival Suitors, Workplace Feud, Adoption Request, Broken Engagement, Elopement, Secret Admirer, Inheritance Dispute) as datapack JSON, each with its trigger | `data/colonyrelations/relationship_events/*.json` (generated from `tools/textgen/phase4.py`); triggers in `LifeEngine#triggers` (Love Triangle, Secret Admirer, Workplace Feud, Broken Engagement), `LifePaths` (Adoption Request, Rival Suitors, Inheritance Dispute), `Effects` "elope" (Elopement) |
| New effect and requirement types: `pick` (winner/loser by a stat, Loyalty or a coin toss), `court` (force or a normal roll), `fight`, `depart`, `reassign`, `adopt`, `elope`, `reputation`, `grant` (Wedding Ring back), `player_state`, `mend_days` on `state`; requirement `owner` | `events/Effects`, `events/EventDef` |
| Event window with up to 5 choices | `client/WindowRelationEvent`, `gui/relation_event.xml`, `network/EventOpenPayload` |
| **Town Hall Social tab**: couples with a Romance bar and whether they share a home, a Family tree button each; decisions waiting, with Resolve; upcoming weddings, scheduled events and grief endings; the player's Reputation bars; colony happiness from relationship moods (top 6); the Leader's Household and adoptable children with Adopt | `core/SocialViews#build`, `client/SocialTab` (bookmark), `client/WindowSocial`, `client/WindowSocialBook` (stand-alone window for the command), `assets/minecolonies/gui/townhall/colonyrelations_layoutsocial.xml`, `gui/townhall_social_tab.xml`, `gui/social.xml` |
| **Family tree window**: the citizen in the middle, parents above, spouse beside, siblings to the side, children below; departed relatives greyed with the day they died or left; click to re-centre, Back to go back | `core/SocialViews#family`, `client/WindowFamilyTree`, `gui/family_tree.xml`, `network/FamilyTreePayload` |
| **Adoption** (spec 5 and event 10): the child gets MineColonies' family links (setParents, addChildren, addSiblings, as `ReproductionManager` does for a birth), Trust 70 and Affinity 60 toward each parent, a home with them if there is a bed, a permanent memory | `core/life/Family#adopt` |
| **Leader's Household** (spec 6): the owner names a Residence; the spouse moves in; the leader can adopt into it; with `leaderHouseholdChildren` a child arrives after 10 married days with Romance above 70, with the leader's surname, Loyalty 80 toward the leader | `core/romance/Household`, `core/life/Family#leaderChild`; personal event `household_arrival` |
| **Reputation profile** (spec 4): Just, Merciful, Strict, Generous, Romantic-minded from event choices; citizens whose traits favour the player's top profile gain Loyalty toward them 20 % faster | `core/Reputation`, used in `RelationsService` where Loyalty changes |
| Debug command: `debug fire <event> <a> [b] [c]`, any event, up to 3 citizens, says which roles are missing | `command/RelationsCommands#fire`, `EventService#handRoles`, `#missingRoles`, `#fireByHand` |
| Player commands: `social`, `family <citizen>`, `reputation`, `household`, `household set`, `household surname <word>`, `adopt <child>` | `command/RelationsCommands` |
| Texts: 9 events, moods, Social, family tree, reputation and household strings | `tools/textgen/phase4.py` → `en_us.json` (866 keys) |
| Network | `SocialRequestPayload` / `SocialViewPayload`, `FamilyTreePayload` (protocol 3) |
| Tests | 67 JUnit (new: `LifeTriggersTest` for the four engine triggers, `ReputationTest`; `EventDefTest` covers all 16 files) and the in-game test above |

## Event triggers (when each comes up on its own)

| Event | Trigger | Cooldown (ours; divided by `eventFrequency`) |
|---|---|---|
| 3 Love Triangle | two citizens with Romance ≥ 40 toward the same free adult; the two keenest are named | 10 days per target |
| 5 Rival Suitors | a player courts a citizen and another citizen has Romance ≥ 40 toward them | 10 days per player and citizen |
| 6 Workplace Feud | two Rivals or Enemies (either way round) share a workplace | 7 days per pair |
| 10 Adoption Request | a child who is orphaned or has no home, and a married couple not related to them (fewest children first) | 10 days per child and couple |
| 11 Broken Engagement | an engaged couple where either one's Trust in the other is below 40 | 7 days per pair |
| 12 Elopement | Wedding Blessing → Postpone (20 %) or Refuse (50 %) | — |
| 14 Secret Admirer | a Reserved citizen, free, with Romance ≥ 40 toward someone free, who knows the colony owner (Familiarity 10, ours: "confides in leader") | 14 days per citizen |
| 15 Inheritance Dispute | a married citizen dies leaving a spouse and grown children | — |
| Household Arrival | the owner's citizen spouse, 10 married days, Romance > 70, a named household with a free bed, room in the colony | next child no sooner than 20 days later |

## Numbers and formulas

Spec numbers are in the event files as written in spec 7. Ours, where the spec gives none:

| What | Value | Why |
|---|---|---|
| Reputation points for choices the spec does not score | Wedding Blessing: Grand feast Generous 2, Refuse Strict 1. Housing: Build Generous 1, Move out Strict 1. Marital Dispute: Mediate Just 2, Leave day Merciful 1. Grief: Funeral Merciful 2, Leave Merciful 1, Keep working Strict 2. New Arrival celebration Generous 1. Neglect: Plan date Romantic 2, Loved gift Romantic 1. Jealousy: Reassure Romantic 1. Adoption Approve Merciful 1. Broken Engagement Compensate Generous 2. Elopement: Bless Merciful 1, Order back Strict 2. Secret Admirer Matchmake Romantic 2. Inheritance: Return to warehouse Strict 2 | Spec 4: the profile is "built from event choices" but only five choices carry points in spec 7. |
| Which traits favour which profile | Strict: Loyal, Proud (spec). Merciful: Gentle, Warm (spec). Just: Practical, Stubborn. Generous: Ambitious, Adventurous, Cheerful. Romantic: Romantic, Jealous | Spec gives two examples; the rest from the trait table's "event preference" column. |
| "Gain Loyalty faster" | ×1.2 on Loyalty gains (not losses) from a citizen with a favouring trait toward a player whose top profile it is. Top profile = most points above 0, ties to the first in the list above. Example: Loyalty +10 from a Proud citizen toward a mostly-Strict player = +12 | |
| Rival (Love Triangle loser) | Affinity lowered to −40 and Respect raised to 30, both ways | The Rival tier's line (spec 2): Affinity ≤ −40 with Respect ≥ 30. |
| Winner's +10 Romance | between the target and the winner, both ways; then the target courts the winner without a roll | Spec: "winners +10 Romance". |
| Contest of skill | the winner is a coin toss after 3 days, then a normal courting roll; the loser −10 happiness for 3 days; 20 % a Workplace Feud the next day | Spec gives no rule for the winner or the days. |
| Public fight (Love Triangle Ignore, failed cooperation) | 4 damage (2 hearts) to each, only while they have more than 6 health, so a fight never kills; witnesses −5 happiness for 2 days | Spec: "injuries", no number. |
| Workplace Feud | Reassign: the one with less Loyalty moves. Public hearing: winner is a coin toss; coworkers +10 Respect to the winner; loser −15 Loyalty, −30 if Proud. Cooperation success: Affinity raised to at least 0, then +20, Tension set to 20. Failure: a fight, both −10 happiness for 3 days. Ignore: coworkers −15 % work speed for 3 days | Spec gives the outcomes, not who wins or how long. |
| Rival Suitors → Step aside | also a normal courting roll between the citizen and the rival | So stepping aside gives the rival a chance. |
| Rival Suitors → Compete | after 5 days, the one the citizen has more Romance for wins; if it is the player, the rival −10 happiness for 5 days; if it is the rival, the player's courtship ends and the rival courts | A player has no happiness to lose. |
| Broken Engagement → Encourage failing (40 %) | both −10 Loyalty (spec), the engagement ends, free after 7 days, the ring goes back | "Reconciliation failed" read as the engagement ending. |
| "Free after 7" | neither may court for 7 days (mark `mend`) | |
| Secret Admirer | refusal −10 happiness for 5 days; moving on −5 for 3 days | Spec gives points, not days. |
| Adoption happiness | parents +12, child +5, for 7 days | Event 10's points with spec 5's 7 days (spec 5 says parents +8; event 10 says +12; the event's number is used). |
| Leader's next child | no sooner than 20 days after the last | Spec says only "after 10 married days". |
| Inheritance → Split evenly | spouse and heirs +3 Trust toward the leader | Spec: "small Trust gains". |

## Deviations from the spec

| # | Spec | Done instead | Why |
|---|---|---|---|
| D39 | Events have "2–4 choices" | Up to 5: Love Triangle's "Back one suitor" is two buttons, "Back <first>" and "Back <second>". | One button cannot say which suitor. |
| D40 | Social tab: "Building module system if supported, else Mixin" | A bookmark added to the built Town Hall window with BlockUI's public `Loader`, the way Colony Trade's and Colony Nations' bookmarks work; the bookmarks are re-spaced so all fit. `/colonyrelations social` opens the same page as a window. | The Town Hall has no module or tab API (ground truth §2); no Mixins in this mod. |
| D41 | Reputation: "NeoForge data attachment on the player" | Points kept in the colony's own save where the choice was made (marks `rep|<player>|<profile>`), summed over all colonies on the server. | No second save to keep in sync; follows the player across colonies the same way. |
| D42 | Unanswered events take "Ignore/default" | Events with no Ignore default to: Rival Suitors Compete, Adoption Deny, Broken Engagement Accept split, Elopement Bless, Secret Admirer Encourage, Inheritance Split evenly, Household Arrival "Spouse names it". | Spec gives no default for these; each is the choice that changes least. Asked as Q16. |
| D43 | Contest "+15 % work", Feud Ignore "building output −15 %" | Walking speed, as every `work_speed` in this mod (D30, R8). | MineColonies has no supported work-speed or output hook (ground truth #7). |
| D44 | Compensate: "10 emeralds or a warehouse gift" | 10 emeralds from the colony's storage. | "A warehouse gift" names no item or amount. |
| D45 | Return to warehouse: "heirs −10 Loyalty" | Spouse and heirs −10 Loyalty; **no items move**. | MineColonies puts a dead citizen's inventory in a grave (`EntityCitizen` line 1610, `createCitizenGrave`), so there is no estate to move. The choice's hint says so. The spouse is counted as an heir. |
| D46 | "New Arrival announcement event" for the leader | A personal decision (`household_arrival`) with New Arrival's three choices, plus a chat announcement. | Lets the leader name their own child, as event 13 does for citizens. |
| D47 | Leader's child needs only the marriage and Romance | It also needs a named household with a free bed and room in the colony (MineColonies' citizen cap). | A child citizen needs a bed and a free citizen slot, as `ReproductionManager` requires for births. |

Q12 (leader divorce) is still open: a player can part ways while courting or engaged, not once married.

## UNVERIFIED in game (with fallback)

| Item | Fallback if it misbehaves |
|---|---|
| Social bookmark position next to MineColonies', Colony Trade's and Colony Nations' bookmarks; the second re-spacing pass | Any error is caught and logged once and the bookmark is left out; `/colonyrelations social` opens the same page. |
| Social page and family tree layout (long names, many couples) | Lists scroll; `/colonyrelations family <id>` and `debug life` print the same data. |
| The leader's child spawning in the household (same calls as a native birth) | Errors are caught and logged; no child, nothing else changes. Turn off with `leaderHouseholdChildren = false`. |
| A reassigned citizen (Workplace Feud, Rival Suitors "authority") leaving their job | Done with MineColonies' own job removal; the hut takes a new worker as usual. |
| Fight damage on citizens with armour (generic damage) | Damage is at most 4 and never below 2 health left; how much armour takes off is not checked. |

## Save format

No schema change except the departed-relative record, which gains the spouse's name (`partner_name`, optional, so 0.3.0
saves load). New marks: `rep|...`, `household|...`, `surname|...`, `pwed|...`, `pchild|...`, `adopted`, `mend`, and the
trigger cooldowns. **Going back to 0.3.0 after 0.4.0 has saved is not supported**: 0.3.0 has no files for the 9 new
events, so decisions waiting for them would never open. Keep the backup made before installing.

## Not in Phase 4 (by the roadmap)

Balance pass and the larger dialogue library (Phase 5); leader divorce (Q12).
