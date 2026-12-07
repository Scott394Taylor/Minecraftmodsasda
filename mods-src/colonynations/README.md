# Colony Nations

AI nations of MineColonies settlements on unexplored land, with diplomacy, trade and joint projects. NeoForge 1.21.1, MineColonies 1.1.1420+, no Mixins.

- Design: [docs/](docs/) (start with [01-architecture.md](docs/01-architecture.md) and [00-ground-truth.md](docs/00-ground-truth.md)).
- Status: Phase 0 and Phase 1, see [docs/phase-1-report.md](docs/phase-1-report.md), plus player relations, quests
  and town life ([docs/10-player-relations.md](docs/10-player-relations.md)): right-click a citizen of an AI town to talk.
  Phase 2 ([docs/11-phase-2.md](docs/11-phase-2.md)): towns build what they grew while you were away, citizens move in
  and out, abandoned towns become ruins (or are removed), blocked sites search further out.
  Phase 3 ([docs/12-phase-3.md](docs/12-phase-3.md)): diplomacy. Meet nations by visiting their towns, then use the
  Town Hall's **Nations** bookmark (envoys) or a townsperson's [Diplomacy] option (in person) for treaties and gifts.
  Phase 4 ([docs/13-phase-4.md](docs/13-phase-4.md)): trade. Each nation's page has a market per town; goods travel by
  caravan to and from your warehouse; weekly contracts under a Trade Agreement; [Trade] in person.
  Phase 5 ([docs/14-phase-5.md](docs/14-phase-5.md)): joint projects. Plan one from a nation's page (trade road,
  bridge, market fair, watchtowers, granary, academy, monument, fortress), send your share from the warehouse,
  keep it up weekly; reneging costs trust.
  Phase 6 ([docs/15-phase-6.md](docs/15-phase-6.md)): diplomatic events with choices (chat card and the Nations
  bookmark), AI nations signing and breaking treaties among themselves (news reaches you), new rulers, and a
  100-day soak with 30+ settlements.
  Tools and planting ([docs/16-tools-and-planting.md](docs/16-tools-and-planting.md)): workers of AI towns always
  carry the vanilla tools of their job, and AI towns lay out, seed and plant farm fields and replant their forests.
  Government v2, Factions module 01, Phases 0 and 1 ([docs/government/design.md](docs/government/design.md)): 13
  historical government types chosen by culture, climate and style, institutional and leader traits, six council
  seats as Town Hall jobs, and a Government bookmark on the Town Hall. History and sources:
  [docs/government/historical-basis.md](docs/government/historical-basis.md); open points:
  [docs/government/risks-and-questions.md](docs/government/risks-and-questions.md).
  Government Phase 2 (design sections 11 to 15): 23 policies (10 shared, one unique per government, each unique one
  citing its source) with slots by Town Hall level, Influence cost, decrees at Authority 60 or a council vote;
  Stability, Legitimacy, Authority and War Support drift towards targets set by traits, policies and Popular Support;
  succession follows each government's rule (heirs, contests, the Thing, elections, the Holy Lordship's Council Rule,
  the Sultanate's contested throne); a player sets each ministry to Advisory, Delegated or Autonomous for its
  policies, with an advisor feed. `/colonynations government <faction>` (operators) shows it all.
  Government Phase 3 part 1 (design section 16): ministers' effectiveness changes outcomes (production, building,
  morale, Legitimacy, War Support, Influence, AI proposals), and every 10 days an AI faction's council picks a course
  from its ministries' needs, its goals and its leader's traits, logged in the faction's history with the reason
  (visible once you have dealt with that faction). Config `government.ministries`.
  Phase 3 part 2 (design section 17): AI rulers speak in character, 30 lines per government type plus trait
  variants, many of them through that government's own institutions (the Assembly votes, the Jarl refers it to the
  Thing, the Doge defers to the Great Council); answers to proposals carry the ruler's words and the reason. The
  Faction panel's Diplomacy tab holds an audience with the ruler: title, name, a greeting and proposals sent by envoy.
  Government Phase 4 (design section 18): AI factions go to war with each other. Grievances (border skirmishes,
  broken treaties, insults, raids) give a casus belli; every 10 days a faction weighs war against Unfriendly or
  Hostile rivals by the goal's value, its chance, War Support, its ruler's aggression, the strength gap, weariness and
  treaties; a far weaker target gives in to an ultimatum. Honor-bound governments need a casus belli and never break
  a treaty for war, and truces bind both sides. Wars are fought as abstract battles and sieges with casualties in
  simulated towns only; war score sets the peace terms (white peace, tribute, reparations, humiliation). Players who
  have met both sides get the news with the rulers' own words; the Faction panel shows wars and truces;
  `/colonynations war` (operators) lists them. Config `government.war`.
  Government Phase 5 part 1 (design section 19), only with `government.war.againstPlayers` on (off by default): AI
  factions may go to war with a player's faction, always after an ultimatum the player can meet; their raids go
  through MineColonies' raid system (raider type by culture, from the enemy's side) only while MineColonies' raiders
  cannot break blocks or doors, otherwise they are settled without raiders; caravans near the enemy can be
  intercepted; the player answers peace offers and proposes terms. The War Room on a foreign faction's Diplomacy tab
  shows the war (score, losses, strength estimate, allies, raids) and gives the Sovereign Meet/Refuse, Accept/Decline,
  the peace composer and declarations. Player against player stays off (and is left to War 'N Taxes when loaded).
  Government Phase 5 part 2 (design section 20): joint projects between the two sides become contested objectives
  that the side ahead besieges, and only the side holding one gets its benefits; a member of the player's faction
  takes an AI town by holding the area around its Town Hall (16 blocks, 300 seconds) while none of its guards is in it,
  and during the war that town's guards treat the faction's members as hostile (MineColonies' Hostile rank, taken back
  at peace). A taken town is occupied, not handed over.
  Government Phase 6 part 1 (design section 21): long low Stability (below 35 for 20 days) is unrest. An AI faction in
  unrest may reform its government to another type its culture allows (a council debate and vote, then a transition)
  or, with low Legitimacy, rise in revolution: a new government or a coup, a new ruler, and 30 days of lower output.
  Your own faction is never overthrown; you can reform your government from the Reform page of the Government tab
  (Influence, a council vote, a transition). Config `government.reforms`, `revolutions`, `reformCost`.
  Government Phase 6 part 2 (design section 22): government events. 20 can happen now: succession crises (Monarchy,
  Pharaonic Throne, Sapa Empire), the barons' demands, a challenge at the Thing, a lord failing to attend, a poor flood
  year, a storehouse shortfall, an ostracism vote, a deadlocked election, a contested tanist, the divine king's failing
  standing, a disputed chapter election, flooded mines, and six for any government (holy day, corruption, harvest,
  council feud, war, hunger). Each historical one cites the Historical Basis and says what is a game situation. AI
  rulers answer at once; your faction answers on the Events page of the Government tab within 5 days. Config
  `government.events`, `eventChance`.
  Government Phase 7 part 1 (design section 23): war captives. The winner of a battle, siege or raid takes part of the
  loser's casualties captive (only from towns Colony Nations simulates: your colonies never lose a citizen). Holding
  them lowers Stability as their share of your people grows; they may flee or revolt; their faction and its allies
  think less of you. Only the Jarldom (farms), Polis (state mines) and Pharaonic Throne (crown estates) put them to
  work, in simulated towns, at half rate. They leave by ransom (12 emeralds each, paid by their faction; yours arrive
  by payment caravan), exchange at peace, manumission (Jarldom) or release. Captives are never items. Captives page on
  the Government tab. Config `government.captives.enabled`, `enableCaptiveLabor`.
  Government Phase 7 part 2 (design section 24): the Sultanate's institutions in AI factions' simulated towns. The
  jizya, a per-head tax on people of a protected religion (a stand-in share until the Religion module), pays the
  Janissary corps; a devshirme levy every 60 days takes subject people from towns that are not major cities into the
  corps and palace service; the corps is paid, wants an accession donative from each new ruler and revolts when
  unpaid; a fifth of the Sultanate's war captives joins it. Config `government.sultanate.enabled`, `protectedShare`.
  Government Phase 7 part 3a (design section 25): while a faction's capital is a loaded colony, its captives live there
  as real citizens with captive status (an AI capital gives them up to a quarter of its beds; your colony only free
  beds, so none of your citizens moves out). They are always adults, never guards, only do the documented work
  (farmer or miner), keep half the skill of your free adults, have no partner, and Colony Relations 0.5.0 or later
  refuses them courtship, romance and marriage. They leave when ransomed, exchanged, released or when they flee;
  freed thralls stay as free citizens. Popular Support now counts the franchise: adult citizens who are not captives
  (`government.polisFranchise = HISTORICAL` counts a Polis's adult men only, as Athens did). Config
  `government.captives.realCitizens`.
  Government Phase 7 part 3b (design section 26): the Institutions page says which institutions act in play, which are
  council seats, which are not in play yet and which come with a later module
  ([institution audit](docs/government/institution-audit.md)). The data check now also refuses any killing rite
  outside the history notes and any person as an item or trade listing. The Mining Free Town's mining institutions cite a published
  study instead of a thesis.
  Government Phase 7 part 3c (design section 27): every institution that is not waiting for a later module now acts in
  play, and the Institutions page says how under each one ("In play: ..."). For example a Monarchy's barons vote on
  heavy taxes and conscription, a Merchant Republic's Great Council votes on every policy and its Council of Ten
  uncovers plots, an unhappy Polis Assembly blocks war and treaties, a Shogunate trades only with holders of a trade
  agreement, a Jarldom's ship levy and retinue change its war strength, Clan Chiefdoms raid cattle and settle feuds
  by compensation, river towns of the Pharaonic Throne live by the flood, and the Mining Free Town's mines thin out
  until drainage works are paid for. The numbers are game balance. Config `government.institutions.enabled`.
  Factions, module 02, Phase 1 ([docs/factions/design.md](docs/factions/design.md)): all of a player's colonies form
  one faction; invite other players (`/colonynations faction invite|accept|leave|stay`), who get Officer or Friend rank
  in every faction colony; leaving takes your colonies after 3 days; a lost capital passes to the next settlement by
  tier, population and distance, and a faction with no settlement left ends. Phase 2: the Faction panel (key comma,
  change it under Controls) lists every faction you or your faction have met, with its leader, government, culture,
  standing, settlements and statistics; factions you have not met never appear (design section 11; keys of all
  in-house addons: [docs/factions/keybinds.md](docs/factions/keybinds.md)). Phase 3: the faction network. Each
  settlement has a connectivity score to its capital (distance, faction roads, foreign and hostile towns on the way);
  a route past a Hostile faction cuts a settlement off (morale and faction Stability fall). AI factions build roads;
  connected AI towns share freight, migrants and building knowledge and take roles (breadbasket, mining town, port,
  fortress) with production bonuses. Your own faction's panel shows it all (design section 12). Phase 4: faction
  goals. Each AI faction picks a primary and a secondary goal (Territorial Expansion, Maritime Commerce, Raiding and
  Tribute, Hegemony and 7 more) from its government, climate, capital terrain, culture and traits; government weights
  cite the Historical Basis (section 14). Goals steer which treaties it values, how often it proposes, how far it
  expands, what it builds, its roads and its raids, and goal pairs drift Opinion between factions (conflicts and
  solutions). The panel reveals an AI faction's goals as you deal with it (design section 13). Phase 5 closes spec
  02: a 100-day soak with 10 AI factions and a balance test over 23,400 new factions check the goals, and
  `/colonynations goals <faction> [review]` (operators) shows a faction's goal scores (design section 14, with the
  data-flow diagram, package map and compatibility notes). Roadmap: [docs/factions/roadmap.md](docs/factions/roadmap.md).
  Territory and Borders, module 03, Phase 1 ([docs/territory/design.md](docs/territory/design.md)): every chunk near a
  faction's settlements belongs to the faction with the strongest influence there. Influence fades with travel cost,
  so borders follow mountain ridges and rivers, an ocean stops a faction unless its government has naval capacity
  (Jarldom, Merchant Republic, Polis, or the Seafaring trait), roads extend control, and a colony's claimed chunks are
  always inside its own faction's land. Close borders are contested; a border moves only after the challenger leads
  for 3 evaluations. Government sets the expansion drive (Historical Basis section 15). The server computes it a slice
  per tick, never loads or generates a chunk to do it (unexplored land is estimated from the world generator and
  refined when it loads), and saves it per dimension. Borders are political only: MineColonies claims and protection
  are unchanged. Operators: `/colonynations territory here|stats|faction <id>|recompute`. Config section `territory`.
  Phase 2 (design section 8) draws it: on Xaero's World Map each faction's land is filled in its colour (30 percent),
  outlined on its outer edge, contested chunks are striped in both colours, and hovering shows the faction, its
  government, your relation, its nearest settlement and "Contested with X". You only see your own faction and factions
  you have met, and only over land you have explored. Semicolon switches the layer on or off; F6 opens a built-in
  territory map (works without Xaero) with settlement markers, drag and zoom. Client settings (opacity, outline width,
  your own colour for any faction) are in `colonynations-client.toml`; the server sends at most 8 KB a second per
  player (`territory.sync`). Xaero's World Map needs one small client Mixin to accept the layer (Scott's decision
  D-T1). Phase 3 (design section 9): the same layer on Xaero's Minimap (the second and last allowed Mixin), a "You are
  entering [Faction]" toast when you cross into a faction's land (once per 30 seconds per faction; client setting),
  a `FactionEnteredEvent` for other mods, and a server visibility mode `explored` that shows only land you have been
  near. Phase 4 (design section 10): borders change relations. Two factions that have met and share a border slowly
  dislike each other (opinion drifts down to -20 times how long and how contested the border is), or like each other
  under Open Borders or an Alliance; contested land between AI factions can cause a Border Dispute (a border skirmish
  that gives the victim a casus belli), and between you and an AI faction it can bring the "A Line in the Grass" event.
  Caravans between neighbours are safer and AI factions value a trade road, bridge or market fair with a neighbour
  more. The API gives each pair's shared border, contested chunks, capital cost distance, crossings per day and a
  proximity figure for the coming Balance of Power module; operators: `/colonynations territory adjacency <faction>`;
  config `territory.adjacency`. Phase 5 (design section 11) closes spec 03: an AI faction's goals and ruler change how
  far its land reaches (Territorial Expansion and an Ambitious ruler push it out, Seclusion and a Cautious ruler pull it
  in; together the strength moves by at most 40 percent up or 30 percent down), high-drive governments gather more settlements from farther away
  and consolidating ones fewer from nearer, and a finished harbour project gives both partners the reach over water.
  With 20 factions and 70 settlements the territory costs under 20 microseconds per tick averaged over a day (the
  spec's limit is 1 millisecond), and borders come out the same however the work is sliced. Operators see a faction's
  drive modifier and founding reach in `/colonynations territory faction <id>`; config `territory.drive`. On a real
  (non-flat) world, working out the terrain of a chunk nobody has visited took about 6 ms on the test server, too long
  for a server tick, so since 5.1 (design section 11.8) that work runs on a background thread and the server only
  collects the answers; `/colonynations territory stats` shows the thread, config `territory.estimateThread` turns it
  off. Roadmap: [docs/territory/roadmap.md](docs/territory/roadmap.md).
  Balance of Power, module 04, Phase 1 ([docs/power/design.md](docs/power/design.md)): every dawn each faction gets a
  score from 0 to 100 and a world rank from three pillars, military (its people, and the host the war system fights
  with, made stronger or weaker by its real colonies' guards: armour, weapons, training and military research, and by
  its wars of the last 100 days), diplomacy (Influence, trust, and how strong its treaty partners are) and economics
  (people, territory, network, emeralds, income, production, trade). Each pillar shows what the faction could field
  and what it fields now. 100 is the strongest faction in that pillar; the weights (0.40, 0.25, 0.35) are datapack
  data (`bop_weights/`). A 30-day history shows whether a faction is rising or falling. The Faction panel's Statistics
  tab shows the score, rank, trend and three bars for your own faction and, while you have an Alliance, your ally.
  Other mods can read it and add inputs through the API. Operators: `/colonynations power`, `power faction <id>`,
  `power now`; config section `power`.
  Phase 2 (design sections 10 and 11): other factions' power is now shown as an estimate with a range, as good as what
  you know of them: 40% error if you have only heard of them, 20% once you have met, 15% with a trade agreement, 5%
  with an alliance (or a spy from another mod). Paranoid AI rulers think rivals are stronger than they are, Ambitious
  ones weaker. Every dawn each faction also works out how threatening every faction it knows is, from that faction's
  power, how close it is, how much army it has under arms, and what it seems to intend (its goals, past wars,
  grievances, broken trust, bad opinion, ultimatums), and calls it low, significant or severe. Your own faction's
  Statistics tab lists your 5 biggest threats with the reasons and a ranking of every faction you have met; the
  faction list's Power sort uses the same estimates. Threats change nothing in the AI's behaviour yet: strategies
  and their effect on war and treaties follow in Phase 3. Operators: `power threats <faction>`,
  `power perceive <observer> <target>`; data `threat_coefficients/`, `trait_modifiers/`; config `power.threat`.
  Phase 3a (design section 12): every dawn each AI faction picks how it responds to each significant threat, and
  whether to strike a weaker or distracted neighbour: Balance (allies and arms; a very weak faction seeks a protector),
  Bandwagon (side with the threat), Buck-pass (leave it to a closer neighbour), Opportunist, Hegemonic, Seclusion or
  Accommodate. The choice weighs its government (weights cite the Historical Basis, section 16; Mining Free Town is
  `UNVERIFIED`), its government and leader traits, and how well each answer fits (how weak it is, allies, proximity,
  intent); a choice holds 30 days unless the threat changes sharply, and an Honor-bound faction never picks an answer
  that would break a treaty. Your own faction's Statistics tab lists how known factions respond to you (which answer
  from a trade agreement up). Operators: `power strategies <faction>`, `power strategy <observer> <target>`; data
  `strategy_weights/`; config `power.strategies`; event `StrategyChangedEvent`.
  Phase 3b (design section 13): the choice now acts, and each answer has a cost. A balancing faction arms (stronger in
  war, its towns build defences sooner) and pays upkeep every day; if it cannot pay, its Stability drops. Factions
  that share a threat grow friendlier ("Common enemy" opinion, up to +20) and value alliances and defensive pacts
  with each other more; those that balance against the same faction and are bound by such treaties form a coalition
  (also against your faction: your Statistics tab lists it). A bandwagoning faction loses Legitimacy and pays tribute
  to the stronger AI faction every 30 days. Opportunist and Hegemonic factions value war on their target more, may
  press a neighbour they are merely Neutral with (a far weaker one pays tribute instead of fighting), expand faster,
  and look more hostile to everyone, which invites coalitions against them. A secluded faction arms and expands
  less. War is also likelier when a rising faction nears a declining leader. All sizes are game balance in
  `threat_coefficients/` (`effects`). Tribute and vassal treaties follow in Phase 3c. Operators: `power coalitions`;
  config `power.strategyEffects`; event `CoalitionFormedEvent`.
  Phase 3c (design section 14): treaties of submission. In a tribute treaty the weaker side (by Balance of Power) pays
  the stronger 5% of its funds, at most 20 emeralds, every 30 days, for 120 days. An AI faction offers one only to the
  power it bandwagons with; you can propose one, and the treaty composer shows who would pay whom. A vassal treaty
  comes only from a war or an ultimatum (war goal Vassalization; Release of a vassal frees one): it binds both
  sides like an alliance, the vassal pays 10% (at most 40) every 30 days, lord and vassal cannot make war on each
  other, and a lord holds at most 4 vassals. A Hegemon's ultimatum now demands vassalage. An AI vassal that reaches 0.9
  of its lord's power revolts unless it keeps its word; an AI faction never makes your faction its vassal. Tribute owed
  to your faction arrives by caravan with ransoms (into the faction's treasury if it has no government); tribute your
  faction owes leaves its treasury. The treaty list shows who pays. All sizes are game balance in `treaties/`; the
  history behind the two treaties is in the Historical Basis, section 17. Operators: `power strategies <faction>` adds
  the faction's lord, vassals and tribute; config `power.vassals`.
  Phase 4 (design section 15, version 0.36.0-power4): a 200-day test with 10 AI factions, one given a large head
  start (2,000 emeralds and 60 more people, sizes chosen for the test), shows how the world answers a leader. In its
  first run a faction far ahead that stayed distant and peaceful drew no balancing: the others judge a threat by how
  close it is and what it seems to intend as well as by its power. A leader that borders others and looks hostile made
  many of them balance against it, but coalitions stayed rare and short, because a coalition needs alliances or
  defensive pacts among its members. Scott then chose a runaway-leader rule (D-P40, design section 12.6): a faction
  far ahead of every other faction someone knows (from 1.5 times the next strongest, fully from 2.5 times) now draws
  Balance from those who know it, even when distant and peaceful, and that includes a strong peaceful player's
  faction. Factions that balance against the same faction also sign a defensive pact or an alliance one standing tier
  sooner (a reading of the spec, design 13.3). With both, the distant leader drew Balance (283 strategy-days, none
  before) but still no coalition, because its lead faded before pacts followed; coalitions against the threatening
  neighbour lasted longer (77 coalition-days against 20, up to 3 members). No faction sided with the strong, so the AI
  made no tribute or vassal treaty by itself. With the module on there were fewer wars and more treaties than without
  it; its daily work for 10 factions took at most 5.94 ms on any day after day 1 (14.69 ms in the first run). Before
  and after: design section 15.7.
  Roadmap: [docs/power/roadmap.md](docs/power/roadmap.md).
  Outposts, module 05, Phase 1a ([docs/outposts/design.md](docs/outposts/design.md), version 0.37.0-outposts1a): an AI
  faction can found an outpost, a small forward settlement supplied by one of its own settlements, its parent. The site
  must lie within a cost distance of 30 chunks of the parent (forest and hills cost more to cross than plains), at least
  12 chunks from any other faction's settlement or outpost, outside another faction's uncontested land unless the two
  are at war or allied (or the founder is the land's lord by a vassal treaty), and with no chunk of its MineColonies
  claim already claimed. A faction may hold one outpost per settlement plus one. Founding costs 40 emeralds, plus 1 per chunk of cost
  distance and 20 per outpost already held, and the parent sends 3 people, 30 wood, 20 stone and 15 food and must keep
  at least 5 people (game balance, in `outpost_rules/`). The outpost starts as a Hamlet with a level-1 Town Hall. It
  builds at most 3 huts besides the Town Hall, only from an allowed list (guard tower, barracks, warehouse, cook, mine,
  quarries, lumberjack, fisherman, builder; `outpost_buildings/`), each up to level 3 like the Town Hall, and grows to at
  most 8 people. An outpost becomes the capital only when no full settlement is left. So far only an operator's
  command founds outposts, for AI factions with a simulated parent; the player charter and the wall come in later
  phases. Operators: `/colonynations outpost list|info|found`; data `outpost_rules/`, `outpost_buildings/`; config
  `outposts`; event `OutpostFoundedEvent`.
  Phase 1b part 1 (version 0.39.0-outposts1b) makes AI outposts real MineColonies colonies: a full outpost (3 counted
  huts) refuses a fourth hut through MineColonies' own place-huts permission, a hut that still gets in (or one not on
  the allowed list) is taken down a tick later and its item handed back, and a citizen above the cap of 8 is removed
  (config `outposts.capEnforcement` and `outposts.undoExtraHuts`, both on). Before removing the addon, set
  `capEnforcement = false` and load the world once, so every place-huts permission Colony Nations took is given back;
  "move in" stays off in outposts either way.
  Roadmap: [docs/outposts/roadmap.md](docs/outposts/roadmap.md).
  Religion, module 07, Phase 1 ([docs/religion/design.md](docs/religion/design.md) section 12, version
  0.42.0-religion1): nine traditions, each sourced in Historical Basis section 20
  ([docs/religion/historical-basis.md](docs/religion/historical-basis.md)). Every faction has a state religion that
  follows its government (Latin Christianity for the six European governments, Norse, Buddhism and Shinto, Egyptian,
  Inca, Greek, Classic Maya, Islam); a player's faction without a government follows Latin Christianity (config). Every
  settlement counts its people by religion: real colonies person by person (a child follows a parent, a captive keeps
  its home religion), simulated towns as numbers. A Mining Free Town starts with 30% Utraquists and a Sultanate with
  30% non-Muslim subjects, who now set its jizya and levy. Devotion (0-100) drifts toward 20 until temples and customs
  arrive (Phases 2a and 2b). A faction loses up to 10 Stability when its people do not share its state religion (less under
  a tolerant policy) and gains up to 5 when they all do. Operators: `/colonynations religion faction|town|citizens|now|set`;
  data `traditions/`; config `religion`; event `StateReligionChangedEvent`.
  Phase 2a part 1 (design section 13, version 0.44.0-religion2a): the Temple hut (crafted from planks, a golden scepter
  and a book; levels 1-5) and its Clergy workers (1, 1, 2, 2, 3 by level). Clergy raise the devotion of the state
  religion's people in their settlement. The temple's blueprints come in five style packs of our own, "Colony Nations
  Temples: Valeborn / Northfolk / Stonehold / Sunreach / Jadecourt", with one documented building form per tradition
  (parish church, hall and cult house, temple and shrine, mud-brick shrine and walled precinct, courtyard temple,
  temenos, pyramid and plaza, mosque); sizes and materials are game choices. Build it with the build tool from one of
  these packs. The packs are generated by `tools/blueprints/gen_temples.py` (CI checks they match).
  Phase 2a part 2 (design section 14, same version): AI villages and larger towns plan a temple (one each, like a
  library), build it in their state religion's form when they become real colonies or catch up, staff it through
  MineColonies' auto-hiring and upgrade it as the town grows. Clergy titles from the sources (Parish priest, Goði, Imam,
  ...) show on the faction panel and in `/colonynations religion town <id>`; MineColonies' own windows say "Clergy".
  Phase 2b part 1 (design section 15, version 0.49.0-religion2b1): 25 customs from the sources, each with a benefit and
  a cost (Mass, holy days, Lent, tithe, alms, All Souls; blót feasts, rune stones; temple dues, Obon; Wag, Sokar and Min
  festivals, offerings, ka-servants; Inti Raymi and Capac Raymi, fasts, ceque shrines; Panathenaia and Dionysia,
  Thesmophoria; period endings, ancestor rites; Friday prayer, Ramadan, zakat, waqf, grave visits), on a 120-day game
  year (`religion.yearDays`). AI factions keep their state religion's customs: devotion, Stability and Legitimacy,
  alms, zakat and tithes paid through the treasury to their towns, and feast days, fasts and lost work in their
  simulated towns. Data `customs/`; config `religion.customs`.
  Phase 2b part 2 (design section 16, version 0.52.0-religion2b2): in real colonies, at a service or festival a share of
  the state religion's adults leave work or idleness and walk to the nearest temple (else the Town Hall) and stay until
  it ends, through the one Mixin into MineColonies' citizen AI that Scott allowed (decision D-R1). Guards, builders,
  couriers, the clergy, children, captives and other religions never go, and sleep, food, sickness and raids come first.
  Adherents carry a happiness modifier from the customs (relief for the least happy). Player factions now keep customs
  too; customs paid into town purses wait for the Emerald Economy's player treasury. The Pharaonic temple exemption keeps
  each town's clergy out of its levy. `/colonynations religion town <id>` shows today's service and who is there.
  Phase 3 (design section 17, version 0.61.0-religion3): people change religion. Each day a person may convert to a
  religion of the people around them (their town, with a spouse counting three times and each coworker once) or of a
  neighbouring faction whose town is within 600 blocks or across a shared border. The daily chance is a base of 1% (a game
  number) x their share, weighted by how readily that religion spreads, x (1 - devotion/100) x compatibility x the
  faction's policy (design 7.1, worked examples in section 17). Converts start at
  devotion 30. Migrants between simulated towns take their religion with them. Config `religion.conversion`,
  `conversionBase`, `conversionBorderRadius`, `conversionBorderDecay`; `/colonynations religion town <id>` lists the
  last dawn's converts.
  Phase 4a (design section 18, version 0.63.0-religion4a): missionaries and apostles. A faction whose state religion and
  government have a documented missionary (design 6.1; never an ethnic religion, never the Shogunate) sends one from a
  temple of level 2 or more to another faction's town for 30 days and 5 Influence; each mission there adds to that
  religion's pull (one mission 0.5, two 0.75). An apostle (a universalizing religion, temple level 4 or more) founds a
  lasting congregation where the religion already has 10%, for 20 Influence and 10 emeralds (pull 0.5). Refused at war,
  toward a Hostile faction or where the host bans the religion. AI factions decide on their review day, more often with a
  faith-spreading goal. Other mods can cancel conversions (`ConversionEvent`) and hear of congregations
  (`CongregationFoundedEvent`). Config `religion.missions`, `missionDays`, `missionInfluence`, `congregations`,
  `congregationInfluence`, `congregationEmeralds`, `missionReviewDays`, `missionRadius`; admin commands
  `/colonynations religion missions`, `religion mission <faction> <settlement>`, `religion congregation <faction>
  <settlement>`.
  Phase 4b (design section 19, version 0.68.0-religion4b): conquest and policies. A town occupied in a war or gained by a
  peace term counts as taken: the holder's religion and policy then decide its conversions. Under conquest conversion
  (Military Order State, optionally an Ecclesiastical Principality) conversion to the holder's religion is 4x as likely
  for 100 days (then 2x), and for those 100 days the town may rise (0.002 x the share outside the holder's faith a day,
  holder's Stability -5) until converts bring that share under 20% (the Christburg treaty's rights for converts).
  Incorporation (Sapa Empire) is 1.5x in a taken town. A Monarchy or an Ecclesiastical Principality may change its policy
  for 25 Influence if the ruler decrees it or the council agrees. The Sultanate's protected communities of 10% or more
  keep their own worship (communal autonomy), and its dervishes also preach in towns it occupies. Config
  `religion.conquest`, `conquestDays`, `policyChangeInfluence`; admin commands `/colonynations religion conquests`,
  `religion policy <faction> [<policy>]`.
  Phase 5a part 1 (design section 20, version 0.72.0-religion5a): religion between factions. Factions of one state
  religion grow a "Shared faith" opinion bonus (up to +10) and value treaties with each other 5 higher; co-religionists at
  opinion 25 or more add to a faction's Diplomacy power (the religious bloc, at most 3 x 100 BoP). Two different
  religions in contact (a shared border, or a mission or congregation between them) get "Religious friction" (-8, x 1.5
  with a mission, x 0.4 when only one religion is universalizing, none between two ethnic religions; 5 more for a pious
  leader) and 0.10 threat intent. A missionary turned away, a congregation closed by a ban and a festival dispute on a
  border are religious incidents (opinion -10 both ways, fading over 60 days; news for those who met both;
  `ReligiousIncidentEvent`). Goals' faith friction now applies between factions of different religions. Config
  `religion.relations`; admin command `/colonynations religion relations [<faction>]`.
  Phase 5a part 2 (design section 21, version 0.72.0-religion5a): holy war and changing the state religion. Governments
  whose model documents religiously sanctioned war (Latin Christian monarchy, merchant republic, ecclesiastical
  principality and military order state; the Islamic Sultanate with its Spiritual council seat filled) hold the casus
  belli "Holy war" against a faction of another religion, never by religion alone: it also needs a religious incident
  between them in the last 120 days or co-religionists (30% of a settlement) under the target's rule. It lasts while the
  grounds hold. A player faction can change its state religion by a reform (60 Influence, the leader's or council's
  agreement, 20 days at -20 Stability target, then Legitimacy -10). An AI Jarldom in contact with a Latin Christian
  faction may convert (chance 0.02 on its review days, doubled by that faction's mission). Config `religion.holyWar`,
  `reform`, `reformInfluence`, `jarldomConversion`; admin commands `/colonynations religion holywar [<faction>]`,
  `religion reform <faction> [<tradition>]`.
  Phase 5a part 3 (design section 22, version 0.72.0-religion5a): pilgrimages. A capital with a temple of level 3 or more
  is a pilgrimage centre of its faith (Capital Settlements' Great Temples will count double). While a faith has a centre
  somewhere, its factions keep their pilgrimage once a year: the Latin pilgrimage, the Ise pilgrimage, the Mysteries at
  Eleusis and the Hajj raise devotion (the Hajj also Legitimacy), and 2% of the adherents are away for the days (the Hajj
  costs 5 emeralds). Each faction's pilgrims go to the strongest, then nearest, centre; players get a news line when
  pilgrims set out or arrive. Config `religion.pilgrimages`; admin command `/colonynations religion pilgrimages`. Other
  modules add centres with `Pilgrimages.registerDestinations`.
  Phase 5a part 4 (design section 23, same version): with Colony Relations 0.6.0-faith, a shared faith is a mild plus
  to how well two citizens get on (a different faith a mild minus; nothing is forbidden), and the colony's clergy
  officiate weddings and funerals where the tradition's sources say they did (Latin Christianity, Utraquist weddings,
  Tokugawa funerals, Islam); the chat names the officiant. Config `religion.relationsLink`.
  Phase 5b (design sections 24 to 26, version 0.75.0-religion5b): a Religion bookmark on the Town Hall (the state
  religion, a composition bar per faith for each holding, customs and when each next falls, this colony's temples and
  clergy with the rites they lead, missions and congregations, the policy toward other religions and a change of state
  religion as buttons, and the codex with its sources); a "Clergy and congregation" tab in the temple (clergy, the
  congregation here, missions in progress, congregations abroad, the upgrade path); and a 200-day soak with 10
  factions, reported in [docs/religion/soak-report.md](docs/religion/soak-report.md).
  Roadmap: [docs/religion/roadmap.md](docs/religion/roadmap.md).
- Data: `src/main/resources/data/colonynations/colonynations/<folder>/*.json`, generated by `tools/textgen/gen_content.py` (edit the Python, then run `python3 -I tools/textgen/gen_content.py .`), validated by `python3 -I tools/validate_data.py .`.
- Config: `serverconfig/colonynations-server.toml`; every system can be switched off.
- Build: GitHub Actions (`.github/workflows/colonynations.yml`), artifact `colonynations-jar`; the job "In-game tests"
  runs the GameTests (`src/gametest`, never shipped) on a test server with MineColonies.
