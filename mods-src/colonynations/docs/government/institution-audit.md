# Institution audit (Government Phase 7 part 3b)

Spec 01 section 1.5: "Every government includes the documented institutions of its model as mechanics, harsh ones
included." Spec 01 Phase 7 asks for "each government's verified institutions". This file checks all 77 institutions
in the government data (`tools/textgen/government.py`) against what the code does on 2026-12-06 (after PR #43).

Each institution's status is in its data (`status`, and `module` when it waits) and shown on the Government tab's
Institutions page, so a player is never told that a rule acts when it does not. `GovernmentContentTest` fails when
this table and the data disagree. The source column is the label in the government's section of
[historical-basis.md](historical-basis.md); the effect sizes of every mechanic are game balance, not historical claims.

| Status | Meaning | Count |
|---|---|---|
| `mechanic` | It has a rule of its own in play: a policy, a succession rule, a government event, captives or the Sultanate's institutions. | 28 |
| `office` | It is a council seat (design section 6): the seat carries the institution's historical name, and its holder's effectiveness E drives that ministry's results (design section 16.1). The institution adds no rule beyond the seat. | 7 |
| `planned` | Not in play yet. Its description says what it should do; Phase 7 part 3c builds it. Where an event already touches it, the last column says so. | 33 |
| `waits NN` | It needs Factions module NN: vassals (04), the Emerald Economy's exchange modes, wages and mint (06), religion (07), or settlements that change hands (08). | 9 |

## The table

| Government | Institution | Source | Status | In play now | What is missing, and where it comes from |
|---|---|---|---|---|---|
| monarchy | royal_decrees | S2 | mechanic | Unique policy Royal Decrees (design 11) | |
| monarchy | fealty | S4 | waits 04 | | Vassal settlements and their levy or scutage need vassal treaties (the war goal `vassalization` and peace term `vassal_treaty` already wait for module 04). |
| monarchy | royal_progress | S1 | planned | | Part 3c: the ruler visits a settlement and its morale and order rise. |
| monarchy | baronial_council | S6 | planned | Event `barons_concessions` (design 22) | Part 3c: heavy taxes and conscription need the barons' counsel (a council vote, never a decree). |
| monarchy | demesne_labour | S5 | planned | | Part 3c: unfree tenants' work on the lord's land adds to the capital's output (simulated towns). |
| monarchy | ransom | S7 | mechanic | Captive ransom in emeralds, event `ransom_offer` (design 23.4) | |
| jarldom | the_thing | S1 | mechanic | Succession rule `thing_confirmed`, event `thing_challenge` (design 13, 22) | |
| jarldom | lawspeaker | S1 | office | Envoy seat "Lawspeaker" | |
| jarldom | retinue | S3 | planned | | Part 3c: the retinue's strength in war depends on the jarl's provisions. |
| jarldom | ship_levy | S2 | planned | | Part 3c: coastal settlements add a ship and crew to war strength (the Viking-Age date stays labeled as debated). |
| jarldom | skald | S4 | planned | | Part 3c: court poetry raises Legitimacy and Influence. |
| jarldom | feud_compensation | S5 | planned | Leader lines offer compensation (design 17) | Part 3c: grievances from killings and insults can be settled by payment instead of war. |
| jarldom | thralls | S7 | mechanic | Captive farm labour, manumission, real captive citizens (design 23, 25) | |
| shogunate | alternate_attendance | S1 | mechanic | Unique policy Alternate Attendance, event `attendance_defied` (design 11, 22) | |
| shogunate | rice_assessment | S2 | planned | | Part 3c: levies follow each domain's assessed farm output. |
| shogunate | elder_council | S3 | office | Envoy seat "Elder councillor" | |
| shogunate | magistrates | S4 | office | Steward, works and spiritual seats (finance, works, temples and shrines magistrates) | |
| shogunate | closed_ports | S5 | planned | | Part 3c: foreign trade only with designated partners. |
| shogunate | status_order | S6 | planned | | Part 3c: hereditary warrior status that keeps warriors out of trade. |
| pharaonic_throne | inundation_corvee | S3 | mechanic | Unique policy Inundation Corvée, event `poor_flood` (design 11, 22) | |
| pharaonic_throne | vizier | S2 | office | Envoy seat "Vizier" | |
| pharaonic_throne | nome_governors | S3 | planned | | Part 3c: a settlement's governor feeds it in famine. |
| pharaonic_throne | ration_economy | S4 | waits 06 | | Wages paid in provisions are the Pharaonic exchange mode of module 06 (spec 06: "state project workers were paid in provisions rather than coin"). |
| pharaonic_throne | flood_measure | S4 | planned | Event `poor_flood` (a poor flood year) | Part 3c: the yearly flood height sets the harvest in river lands. |
| pharaonic_throne | temple_exemption | S5 | waits 07 | | Temple servants and temples come with the Religion module. |
| pharaonic_throne | crown_estate_captives | S5 | mechanic | Captive farm labour on crown estates, labeled inference (design 23, 25) | |
| sapa_empire | labour_tribute | S1 | mechanic | Unique policy Labour Tribute, event `storehouse_shortfall` (design 11, 22) | |
| sapa_empire | storehouse_network | S1 | planned | Event `storehouse_shortfall` | Part 3c: state storehouses feed settlements in famine. |
| sapa_empire | relay_runners | S1 | planned | | Part 3c: messages and envoys travel fast. |
| sapa_empire | quipu_keeper | S3 | planned | Steward seat "Quipu-keeper" | Part 3c: knotted-cord accounts mean fewer stockouts. |
| sapa_empire | no_internal_market | S1 | waits 06 | | State redistribution instead of markets is the Sapa exchange mode of module 06 (spec 06 section 3). |
| sapa_empire | inspectors | S2 | planned | | Part 3c: inspectors check censuses and officials. |
| sapa_empire | mitma | S4 | waits 08 | | Resettling a conquered settlement's people needs settlements that change hands (`cede_settlement` waits for modules 05 and 08). |
| polis | assembly | S1 | planned | Event `ostracism_vote`; Popular Support counts the franchise (design 25.6) | Part 3c: citizens vote on war, peace and treaties. |
| polis | sortition | S1 | planned | | Part 3c: council seats filled by lot, so skill varies. |
| polis | elected_generals | S2 | mechanic | Elections every `government.electionDays` (design 13) | |
| polis | ostracism | S3 | mechanic | Event `ostracism_vote`, whose answer can send the leader away (design 22) | |
| polis | liturgies | S4 | mechanic | Unique policy Liturgies (design 11) | |
| polis | metics | S6 | planned | | Part 3c: resident foreigners live and work without the vote and pay a residence tax. |
| polis | laurion_mines | S7 | mechanic | Captive mine labour, real captive miners (design 23, 25) | |
| merchant_republic | doge_election | S1 | mechanic | Succession rule `elected_life`, event `doge_deadlock` (design 13, 22) | |
| merchant_republic | great_council | S1 | planned | | Part 3c: major decisions need the Great Council. |
| merchant_republic | council_of_ten | S3 | planned | | Part 3c: guards the regime against plots (risings and coups). Counter-espionage has no system to act on. |
| merchant_republic | arsenal | S4 | planned | Works seat "Lord of the Arsenal" | Part 3c: a state shipyard builds fast. |
| merchant_republic | state_convoys | S5 | mechanic | Unique policy State Convoys (design 11) | |
| merchant_republic | hired_companies | S6 | planned | | Part 3c: land wars fought by hired captains paid from the treasury. |
| clan_chiefdom | tanistry | S1 | mechanic | Succession rule `tanistry`, event `tanistry_contest` (design 13, 22) | |
| clan_chiefdom | brehon_judges | S2 | planned | Envoy seat "Brehon"; answer `brehon_judgement` in `tanistry_contest` | Part 3c: compensation settles disputes and lowers tension. |
| clan_chiefdom | poet | S4 | planned | Spiritual seat "Poet" | Part 3c: praise or satire shifts Legitimacy, a rival's too. |
| clan_chiefdom | cattle_wealth | S4 | planned | | Part 3c: herds count as wealth; cattle raids are low-level hostility. |
| clan_chiefdom | fosterage | S4 | mechanic | Unique policy Fosterage, answer `fosterage_bond` (design 11, 22) | |
| holy_lordship | divine_kingship | S1 | mechanic | Succession rule `dual_mode` with heirs, high Authority (70), trigger `divine_low` and event `divine_king_fails` (design 13, 22) | Part 3c adds the rise and fall of Legitimacy with victories and defeats; monuments already add it through Monument Records. |
| holy_lordship | council_rule | S1 | mechanic | Council Rule after a crisis succession (design 13) | |
| holy_lordship | subordinate_lords | S4 | planned | | Part 3c: lesser lords govern secondary settlements. |
| holy_lordship | monument_records | S5 | mechanic | Unique policy Monument Records; each capture adds Legitimacy (design 11, 23.1) | |
| ecclesiastical_principality | chapter_election | S1 | mechanic | Succession rule `chapter_election`, event `chapter_dispute` (design 13, 22) | |
| ecclesiastical_principality | tithes | S3 | mechanic | Unique policy Tithes (design 11) | |
| ecclesiastical_principality | church_estates | S4 | planned | | Part 3c: church lands with labour dues add to output. |
| ecclesiastical_principality | almonry | S3 | planned | Steward seat "Almoner and treasurer" | Part 3c: charity relieves unhappiness and famine. |
| ecclesiastical_principality | lay_advocate | S2 | office | Marshal seat "Advocate (Vogt)" | |
| mining_free_town | mining_freedom | S5 | mechanic | Unique policy Mining Freedom (design 11) | |
| mining_free_town | mining_court | S5 | planned | | Part 3c: a court of the royal official and sworn jurors settles mining disputes. |
| mining_free_town | mint | S1 | waits 06 | | The Mint turns ore into emerald coinage at a rate module 06 sets (spec 06 section 2.4). |
| mining_free_town | ore_depletion | S1 | planned | Event `mines_flood` | Part 3c: deep mines flood and thin out unless kept pumped. |
| mining_free_town | mine_wages | S5 | waits 06 | | Wages in coin economies are module 06's (spec 06 section 3). |
| military_order_state | chapter_election | S1 | mechanic | Succession rule `chapter_election`, event `chapter_dispute` (design 13, 22) | |
| military_order_state | officer_seats | S1 | office | The five seats carry the order's offices (Grand Commander, Marshal, Hospitaller, Drapier, Treasurer) | |
| military_order_state | commanderies | S1 | planned | | Part 3c: each settlement is a fortified house. |
| military_order_state | recruitment | S2 | mechanic | Unique policy Recruitment (design 11) | |
| military_order_state | conquest_conversion | S3 | waits 07 | | Conversion pressure comes with the Religion module. |
| sultanate | jizya | S1 | mechanic | Jizya on protected people in simulated towns (design 24.1) | |
| sultanate | devshirme | S3 | mechanic | Levy every 60 days (design 24.2) | |
| sultanate | janissaries | S4 | mechanic | Janissary corps, unique policy Janissary Corps (design 24.3) | |
| sultanate | rulers_fifth | S4 | mechanic | One fifth of captives to the ruler (design 24.4) | |
| sultanate | timar | S5 | planned | | Part 3c: settlement revenues granted to cavalry commanders for service. |
| sultanate | divan | S7 | office | Envoy seat "Grand Vizier" presides over the council | |
| sultanate | communal_autonomy | S8 | waits 07 | | Protected religious communities are defined with the Religion module (spec 01 section 1.5, "Taxes on religious minorities"). |

## Spec 01 section 1.5 rows

| Section 1.5 element | Phase 0 result (Historical Basis) | In play |
|---|---|---|
| Monarchy: ransom of prisoners of war | Confirmed in period (S7); spec's late-medieval source kept and labeled (S8) | Yes (ransom) |
| Monarchy: military service of vassals; labour dues of unfree peasants | Confirmed (S4, S5) | Labour dues planned (demesne_labour); vassal service waits for 04 (fealty) |
| Jarldom: thralls, farm labour, manumission, obligations of freed thralls | Confirmed (S7) | Yes (thralls) |
| Jarldom: compensation for killings and feuds | Confirmed (S5, S6) | Planned (feud_compensation) |
| Shogunate: hostage effect of alternate attendance; status order; restricted foreign trade | Alternate attendance (S1) and closed ports (S5) in the appendix; status order **corrected** to "samurai status is hereditary and samurai may not trade" (S6) | Alternate attendance yes; status order and closed ports planned |
| Shogunate: captive labour | **Removed**: no source places it in the Tokugawa period | No, by design |
| Pharaonic Throne: inundation-season corvée paid in provisions | In the appendix (S3, S4) | Yes (policy); payment in provisions waits for 06 (ration_economy) |
| Pharaonic Throne: war captives put to labour | POWs enslaved confirmed (S5); kind of labour an inference (S6), labeled | Yes (crown_estate_captives) |
| Sapa Empire: labour tax (mit'a) | Confirmed (S1) | Yes (labour_tribute) |
| Sapa Empire: resettlement (mitma) | Confirmed (S4) | Waits for 08 |
| Polis: enslaved workers in the Laurion mines | Confirmed (S7) | Yes (laurion_mines) |
| Polis: metics; liturgies | Confirmed (S4–S6) | Liturgies yes; metics planned |
| Merchant Republic: slave trade; state galley convoys | Convoys (mude) documented (S5); the slave trade documented (S8) and kept **codex only** (people are never items) | State convoys yes. No person is ever traded (spec 1.5 limit, validator rule of design 26.2) |
| Clan Chiefdom: cattle raiding, compensation, hostages and fosterage, slavery | Cattle wealth and raids, poets and fosterage (S4), brehon compensation (S2, S3) in the appendix; captive labour and slavery **removed** (the model period begins after slavery had died out, S4); hostages kept `UNVERIFIED`, not implemented | Fosterage yes; compensation (brehon_judges) and cattle raiding planned |
| Holy Lordship: captives taken between city-states and shown on monuments | **Confirmed** (S5), not put to labour; any rite involving killing or bloodletting is codex-only | Yes (monument_records); validator rule of design 26.1 keeps such rites out of play |
| Ecclesiastical Principality: tithes; labour dues on church estates | Tithes (S3) and church estates with labour dues (S1, S4) in the appendix | Tithes yes; church estates planned |
| Mining Free Town: royal mining code (claims, court, royalty) | Confirmed (S1, S5; S3 thesis, labeled) | Mining freedom yes; mining court planned; mint waits for 06 |
| Mining Free Town: wage labour in the mines | Confirmed (S5) | Waits for 06 (mine_wages) |
| Military Order State: conquest and conversion of the Prussians | Confirmed (S1–S3) | Waits for 07 |
| Sultanate: jizya; devshirme; Janissary corps | In the appendix (S1–S4) | Yes |
| Sultanate: the ruler's share of war captives | Confirmed (pençik, S4) | Yes (rulers_fifth) |
