# Institution audit (Government Phase 7 parts 3b and 3c)

Spec 01 section 1.5: "Every government includes the documented institutions of its model as mechanics, harsh ones
included." Spec 01 Phase 7 asks for "each government's verified institutions". This file checks all 77 institutions
in the government data (`tools/textgen/government.py`) against what the code does on 2026-12-06 (after PR #43).
Part 3c (design section 27) gave the 33 `planned` institutions rules of their own, in `government/Institutions.java`;
they are now `mechanic`, so none is planned.

Each institution's status is in its data (`status`, and `module` when it waits) and shown on the Government tab's
Institutions page, so a player is never told that a rule acts when it does not. `GovernmentContentTest` fails when
this table and the data disagree. The source column is the label in the government's section of
[historical-basis.md](historical-basis.md); the effect sizes of every mechanic are game balance, not historical claims.

| Status | Meaning | Count |
|---|---|---|
| `mechanic` | It has a rule of its own in play: a policy, a succession rule, a government event, captives, the Sultanate's institutions or (since part 3c) a rule in `government/Institutions.java`; since Religion Phase 2b part 2 also the temple exemption, since Capital Settlements Phase 2 part 2 mitma (`capital/Mitma.java`), and since Religion Phase 4b conquest conversion and communal autonomy (`religion/Conquests.java`), and since Emerald Economy Phase 2b the Sapa Empire's closed markets Phase 4a the Mining Free Town's mint and mine wages, and Phase 4b the Pharaonic ration economy. | 69 |
| `office` | It is a council seat (design section 6): the seat carries the institution's historical name, and its holder's effectiveness E drives that ministry's results (design section 16.1). The institution adds no rule beyond the seat. | 7 |
| `planned` | Not in play yet. Part 3b found 33; part 3c built them all. | 0 |
| `waits NN` | It needs Factions module NN: vassals (04). | 1 |

## The table

| Government | Institution | Source | Status | In play now | What is missing, and where it comes from |
|---|---|---|---|---|---|
| monarchy | royal_decrees | S2 | mechanic | Unique policy Royal Decrees (design 11) | |
| monarchy | fealty | S4 | waits 04 | | Vassal settlements and their levy or scutage need vassal treaties (the war goal `vassalization` and peace term `vassal_treaty` already wait for module 04). |
| monarchy | royal_progress | S1 | mechanic | Every 30 days (AI) the ruler visits the lowest-morale town: morale +10, Legitimacy +1 (design 27) |  |
| monarchy | baronial_council | S6 | mechanic | Heavy Taxes and Conscription always go to the council vote (design 27); event `barons_concessions` (design 22) |  |
| monarchy | demesne_labour | S5 | mechanic | Capital output +5% in simulated towns (design 27) | Labeled simplification: the tenants are not counted, the estate is a share of output. |
| monarchy | ransom | S7 | mechanic | Captive ransom in emeralds, event `ransom_offer` (design 23.4) | |
| jarldom | the_thing | S1 | mechanic | Succession rule `thing_confirmed`, event `thing_challenge` (design 13, 22) | |
| jarldom | lawspeaker | S1 | office | Envoy seat "Lawspeaker" | |
| jarldom | retinue | S3 | mechanic | War strength x1.1 while the capital is fed, x0.9 in famine (design 27) | Pay is not modelled (the Hall's Loyalty to pay waits for module 06's wages). |
| jarldom | ship_levy | S2 | mechanic | War strength +5% per coastal or island settlement, at most +20% (design 27) | No ships exist in play; the levy is strength only. The Viking-Age date stays labeled as debated. |
| jarldom | skald | S4 | mechanic | Legitimacy target +2 and Influence +0.1 a day, x spiritual seat E (design 27) |  |
| jarldom | feud_compensation | S5 | mechanic | AI review days: a border dispute, insult or raid grievance between AI factions at peace is paid off, 10 emeralds (design 27); leader lines (design 17) | Player grievances are not settled this way (players can already make peace or pay tribute). |
| jarldom | thralls | S7 | mechanic | Captive farm labour, manumission, real captive citizens (design 23, 25) | |
| shogunate | alternate_attendance | S1 | mechanic | Unique policy Alternate Attendance, event `attendance_defied` (design 11, 22) | |
| shogunate | rice_assessment | S2 | mechanic | Each town's war share x clamp(0.5 + 0.5 x food made / food needed, 0.75, 1.25) (design 27) | Taxes are not assessed per domain: the Emerald Economy (06) has no domain taxes yet. |
| shogunate | elder_council | S3 | office | Envoy seat "Elder councillor" | |
| shogunate | magistrates | S4 | office | Steward, works and spiritual seats (finance, works, temples and shrines magistrates) | |
| shogunate | closed_ports | S5 | mechanic | An AI Shogunate trades only with holders of a trade agreement (counts as an embargo otherwise) (design 27) |  |
| shogunate | status_order | S6 | mechanic | Stability target +2, war strength x1.05 (design 27) | Labeled simplification: warriors are not separate citizens, so their bar from trade and land is not modelled. |
| pharaonic_throne | inundation_corvee | S3 | mechanic | Unique policy Inundation Corvée, event `poor_flood` (design 11, 22) | |
| pharaonic_throne | vizier | S2 | office | Envoy seat "Vizier" | |
| pharaonic_throne | nome_governors | S3 | mechanic | AI: a famished simulated town gets food from the capital, min(25% of its stock, 3 days of need) (design 27) |  |
| pharaonic_throne | ration_economy | S4 | mechanic | Emerald Economy Phase 4b part 5: the kind and labour taxes fill the capital's storehouse and each dawn it issues every town's food, goods and luxury shortfall, shared by need when short; adequacy of what a town holds sets its economy morale (`economy/tax/Storehouse`, design 12, 20.15) | Wages paid in provisions are the Pharaonic exchange mode of module 06 (spec 06: "state project workers were paid in provisions rather than coin"). Ranks of the ration (specialists, officials) are not modelled for simulated towns (D-E41). |
| pharaonic_throne | flood_measure | S4 | mechanic | River towns' output + the year's flood, -15% to +15% (120-day year) (design 27); event `poor_flood` |  |
| pharaonic_throne | temple_exemption | S5 | mechanic | The clergy of a town's temples are not levied: its war strength counts 1 - clergy / population (Religion Phase 2b part 2, religion design 16.5) | No corvee is drawn per person in the game (Inundation Corvee is a faction-wide policy), so the corvee half has nothing to exempt from. |
| pharaonic_throne | crown_estate_captives | S5 | mechanic | Captive farm labour on crown estates, labeled inference (design 23, 25) | |
| sapa_empire | labour_tribute | S1 | mechanic | Unique policy Labour Tribute, event `storehouse_shortfall` (design 11, 22) | |
| sapa_empire | storehouse_network | S1 | mechanic | AI: a famished simulated town gets food from the best-stocked town, min(25%, 3 days of need) (design 27); event `storehouse_shortfall` |  |
| sapa_empire | relay_runners | S1 | mechanic | Envoys to the faction travel as on a trade road: speed x1.5, risk x0.25 (design 27) | Messages other than envoys have no travel time to change. |
| sapa_empire | quipu_keeper | S3 | mechanic | Food use -5% in simulated towns (design 27); steward seat "Quipu-keeper" | Labeled simplification: better accounts stand for less waste. |
| sapa_empire | no_internal_market | S1 | mechanic | Emerald Economy Phase 2b (0.85.0-economy2b): the Sapa Empire's Market huts stay closed and its citizens never buy at stalls (`economy/market/MarketHut.closedReason`, D-E17, D-E20) | State redistribution instead of markets is the Sapa exchange mode of module 06 (spec 06 section 3). |
| sapa_empire | inspectors | S2 | mechanic | Authority target +2; event `corruption_scandal` half as likely (design 27) |  |
| sapa_empire | mitma | S4 | mechanic | AI factions: a simulated town gained by a peace treaty gives up a quarter of its people to the faction's towns of the same climate, farthest first, and as many settlers come from its most populous towns; nobody returns (docs/capitals/design.md 15.4) | The documented aims (breaking up groups likely to rebel, settlers set over the local people, local competition) have no town-level rule; only the moves are modelled. The share is game balance. |
| polis | assembly | S1 | mechanic | An AI Polis below Popular Support 40 declares no war and signs no treaty (design 27); event `ostracism_vote`; franchise (design 25.6) | Peace is not put to the vote (a war must be able to end). |
| polis | sortition | S1 | mechanic | AI councillors' skills 5..95 instead of 15..75 (design 27) |  |
| polis | elected_generals | S2 | mechanic | Elections every `government.electionDays` (design 13) | |
| polis | ostracism | S3 | mechanic | Event `ostracism_vote`, whose answer can send the leader away (design 22) | |
| polis | liturgies | S4 | mechanic | Unique policy Liturgies (design 11) | |
| polis | metics | S6 | mechanic | Growth +10% in simulated towns; AI residence tax 0.002 emeralds a person a day (design 27) | Metics are not separate people; the tax is a share of the whole town. |
| polis | laurion_mines | S7 | mechanic | Captive mine labour, real captive miners (design 23, 25) | |
| merchant_republic | doge_election | S1 | mechanic | Succession rule `elected_life`, event `doge_deadlock` (design 13, 22) | |
| merchant_republic | great_council | S1 | mechanic | No decree: every policy and reform goes to the council vote (design 27) |  |
| merchant_republic | council_of_ten | S3 | mechanic | Stability target +2; half of the risings are uncovered before they start (design 27) | Counter-espionage has no system to act on. |
| merchant_republic | arsenal | S4 | mechanic | Building +10% in simulated towns (design 27); works seat "Lord of the Arsenal" | Labeled simplification: no ships exist in play, so the shipyard is building speed. |
| merchant_republic | state_convoys | S5 | mechanic | Unique policy State Convoys (design 11) | |
| merchant_republic | hired_companies | S6 | mechanic | AI at war pays 0.5 emeralds a day; on paid days war strength x1.2 (design 27) |  |
| clan_chiefdom | tanistry | S1 | mechanic | Succession rule `tanistry`, event `tanistry_contest` (design 13, 22) | |
| clan_chiefdom | brehon_judges | S2 | mechanic | As feud compensation: AI grievances paid off on review days (design 27); envoy seat "Brehon"; answer `brehon_judgement` | Tension comes with module 04; until then the settlement raises opinion. |
| clan_chiefdom | poet | S4 | mechanic | Legitimacy target +2 x spiritual seat E; each enemy at war -2 (satire) (design 27); spiritual seat "Poet" |  |
| clan_chiefdom | cattle_wealth | S4 | mechanic | AI review days: chance 0.25 per Unfriendly or Hostile AI neighbour at peace of a cattle raid: min(20, 10% of their food), opinion -5, raid grievance (design 27) | Labeled simplification: herds are not counted apart from food. |
| clan_chiefdom | fosterage | S4 | mechanic | Unique policy Fosterage, answer `fosterage_bond` (design 11, 22) | |
| holy_lordship | divine_kingship | S1 | mechanic | Succession rule `dual_mode` with heirs, high Authority (70), trigger `divine_low` and event `divine_king_fails` (design 13, 22); Legitimacy +3 per battle won, -3 per battle lost while the king rules (design 27) | |
| holy_lordship | council_rule | S1 | mechanic | Council Rule after a crisis succession (design 13) | |
| holy_lordship | subordinate_lords | S4 | mechanic | Morale +5 in towns other than the capital; Authority target -3 (design 27) | The lords are not people in play; module 08 (capitals) may give them seats. |
| holy_lordship | monument_records | S5 | mechanic | Unique policy Monument Records; each capture adds Legitimacy (design 11, 23.1) | |
| ecclesiastical_principality | chapter_election | S1 | mechanic | Succession rule `chapter_election`, event `chapter_dispute` (design 13, 22) | |
| ecclesiastical_principality | tithes | S3 | mechanic | Unique policy Tithes (design 11) | |
| ecclesiastical_principality | church_estates | S4 | mechanic | Capital output +5% in simulated towns (design 27) | Labeled simplification: the estates are a share of output. |
| ecclesiastical_principality | almonry | S3 | mechanic | Morale +5 in a town in famine or below morale 40 (design 27); steward seat "Almoner and treasurer" | Alms do not move food. |
| ecclesiastical_principality | lay_advocate | S2 | office | Marshal seat "Advocate (Vogt)" | |
| mining_free_town | mining_freedom | S5 | mechanic | Unique policy Mining Freedom (design 11) | |
| mining_free_town | mining_court | S5 | mechanic | Stability target +2 while Mining Freedom is adopted (design 27) |  |
| mining_free_town | mint | S1 | mechanic | Emerald Economy Phase 4a: the capital mints spare ore into emeralds, cap doubled (`economy/tax/Taxes.mint`, design 6) | The Mint turns ore into emerald coinage at a rate module 06 sets (spec 06 section 2.4). |
| mining_free_town | ore_depletion | S1 | mechanic | Output -1% per 30 days since the government began or the last drainage works, at most -15%; event `mines_flood` answer `drainage_works` starts it over (design 27) |  |
| mining_free_town | mine_wages | S5 | mechanic | Emerald Economy Phase 4a: coin wages to every town each dawn; a day with unpaid wages costs Stability 2 (`economy/tax/Taxes`, design 11.2) | Wages in coin economies are module 06's (spec 06 section 3). |
| military_order_state | chapter_election | S1 | mechanic | Succession rule `chapter_election`, event `chapter_dispute` (design 13, 22) | |
| military_order_state | officer_seats | S1 | office | The five seats carry the order's offices (Grand Commander, Marshal, Hospitaller, Drapier, Treasurer) | |
| military_order_state | commanderies | S1 | mechanic | A town's own building defence x1.25 (design 27) |  |
| military_order_state | recruitment | S2 | mechanic | Unique policy Recruitment (design 11) | |
| military_order_state | conquest_conversion | S3 | mechanic | Its religion policy (the only one it may hold): in a settlement it occupies or gained by a peace term, conversion to its religion x4 for 100 days, then x2; for those 100 days a rising (0.002 x minority share a day, Stability -5) until the minority is below 20% (docs/religion/design.md 6.3, 6.4, 19) | The rising stands for the 1260 Prussian rising and the 20% stop for the Christburg treaty's rights for converts (religion Historical Basis section 20, F65); the factors and chances are game balance. |
| sultanate | jizya | S1 | mechanic | Jizya on protected people in simulated towns (design 24.1) | |
| sultanate | devshirme | S3 | mechanic | Levy every 60 days (design 24.2) | |
| sultanate | janissaries | S4 | mechanic | Janissary corps, unique policy Janissary Corps (design 24.3) | |
| sultanate | rulers_fifth | S4 | mechanic | One fifth of captives to the ruler (design 24.4) | |
| sultanate | timar | S5 | mechanic | Output -5% in towns other than the capital, their war strength x1.1 (design 27) |  |
| sultanate | divan | S7 | office | Envoy seat "Grand Vizier" presides over the council | |
| sultanate | communal_autonomy | S8 | mechanic | Under the protected minority tax, each protected community of at least 10% of a settlement keeps its own worship: its devotion is held as if half served by clergy (docs/religion/design.md 19.5) | Religion Historical Basis (section 20) F231 corrects "millet system": varying local arrangements gave each major community a degree of legal autonomy; F229: the right to practise their religion. Only worship is modelled (no courts); 10% and the half are game numbers. |

## Spec 01 section 1.5 rows

| Section 1.5 element | Phase 0 result (Historical Basis) | In play |
|---|---|---|
| Monarchy: ransom of prisoners of war | Confirmed in period (S7); spec's late-medieval source kept and labeled (S8) | Yes (ransom) |
| Monarchy: military service of vassals; labour dues of unfree peasants | Confirmed (S4, S5) | Labour dues yes (demesne_labour, part 3c); vassal service waits for 04 (fealty) |
| Jarldom: thralls, farm labour, manumission, obligations of freed thralls | Confirmed (S7) | Yes (thralls) |
| Jarldom: compensation for killings and feuds | Confirmed (S5, S6) | Yes (feud_compensation, part 3c) |
| Shogunate: hostage effect of alternate attendance; status order; restricted foreign trade | Alternate attendance (S1) and closed ports (S5) in the appendix; status order **corrected** to "samurai status is hereditary and samurai may not trade" (S6) | Alternate attendance yes; status order and closed ports yes (part 3c) |
| Shogunate: captive labour | **Removed**: no source places it in the Tokugawa period | No, by design |
| Pharaonic Throne: inundation-season corvée paid in provisions | In the appendix (S3, S4) | Yes (policy); payment in provisions since Emerald Economy 4b part 5 (ration_economy) |
| Pharaonic Throne: war captives put to labour | POWs enslaved confirmed (S5); kind of labour an inference (S6), labeled | Yes (crown_estate_captives) |
| Sapa Empire: labour tax (mit'a) | Confirmed (S1) | Yes (labour_tribute) |
| Sapa Empire: resettlement (mitma) | Confirmed (S4) | Yes (Capital Settlements Phase 2 part 2) |
| Polis: enslaved workers in the Laurion mines | Confirmed (S7) | Yes (laurion_mines) |
| Polis: metics; liturgies | Confirmed (S4–S6) | Liturgies yes; metics yes (part 3c) |
| Merchant Republic: slave trade; state galley convoys | Convoys (mude) documented (S5); the slave trade documented (S8) and kept **codex only** (people are never items) | State convoys yes. No person is ever traded (spec 1.5 limit, validator rule of design 26.2) |
| Clan Chiefdom: cattle raiding, compensation, hostages and fosterage, slavery | Cattle wealth and raids, poets and fosterage (S4), brehon compensation (S2, S3) in the appendix; captive labour and slavery **removed** (the model period begins after slavery had died out, S4); hostages kept `UNVERIFIED`, not implemented | Fosterage yes; compensation (brehon_judges) and cattle raiding yes (part 3c) |
| Holy Lordship: captives taken between city-states and shown on monuments | **Confirmed** (S5), not put to labour; any rite involving killing or bloodletting is codex-only | Yes (monument_records); validator rule of design 26.1 keeps such rites out of play |
| Ecclesiastical Principality: tithes; labour dues on church estates | Tithes (S3) and church estates with labour dues (S1, S4) in the appendix | Tithes yes; church estates yes (part 3c) |
| Mining Free Town: royal mining code (claims, court, royalty) | Confirmed (S1, S5; S3 thesis, labeled) | Mining freedom and mining court yes (court: part 3c); mint waits for 06 |
| Mining Free Town: wage labour in the mines | Confirmed (S5) | Waits for 06 (mine_wages) |
| Military Order State: conquest and conversion of the Prussians | Confirmed (S1–S3) | Yes (Religion Phase 4b: conquest_conversion) |
| Sultanate: jizya; devshirme; Janissary corps | In the appendix (S1–S4) | Yes |
| Sultanate: the ruler's share of war captives | Confirmed (pençik, S4) | Yes (rulers_fifth) |
