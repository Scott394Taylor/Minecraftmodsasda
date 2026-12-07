"""Government v2 content (spec 01): 13 governments, government traits, leader traits, climates.

Every institution names the Historical Basis anchor it rests on (docs/government/historical-basis.md) and the source
labels there (S1, S2, ...). GovernmentContentTest fails if an anchor is missing from that file. Edit here, then run
gen_content.py; never edit the generated JSON.
"""

from capitals import capital_loss  # Capitals (spec 08): each government's capital-loss band

MINISTRIES = ["steward", "works", "marshal", "envoy", "spiritual"]

MINISTRY_NAMES = {
    "steward": "Steward / Treasurer", "works": "Overseer of Works", "marshal": "Marshal",
    "envoy": "Envoy / Chancellor", "spiritual": "Spiritual / Cultural seat",
}

# Primary and secondary MineColonies skill per seat (skill names verified in com.minecolonies.api.entity.citizen.Skill).
SEAT_SKILLS = {
    "leader": ["Intelligence", "Mana"],
    "steward": ["Intelligence", "Knowledge"],
    "works": ["Creativity", "Intelligence"],
    "marshal": ["Strength", "Agility"],
    "envoy": ["Mana", "Knowledge"],
    "spiritual": ["Focus", "Mana"],
}

CLIMATES = {
    # priority: lower is checked first; the first climate with a matching biome tag wins (Temperate is the fallback).
    "subterranean": dict(name="Subterranean", priority=10, tags=["c:is_cave", "c:is_underground"],
                         strain="Little farmland; food must be carried in."),
    "frozen": dict(name="Frozen", priority=20, tags=["c:is_icy", "c:is_snowy_plains", "c:is_aquatic_icy"],
                   strain="Long winters: food demand rises in winter."),
    "arid": dict(name="Arid", priority=30, tags=["c:is_desert", "c:is_badlands"],
                 strain="Water and heat: farms yield less away from rivers."),
    "savanna": dict(name="Savanna", priority=40, tags=["c:is_savanna"],
                    strain="Dry seasons: yields swing from year to year."),
    "tropical": dict(name="Tropical", priority=50, tags=["c:is_jungle", "c:is_swamp", "c:is_tree/jungle"],
                     strain="Disease: more citizens fall sick."),
    "highland": dict(name="Highland", priority=60, tags=["c:is_mountain", "c:is_windswept", "c:is_plateau", "c:is_hill"],
                     strain="Steep land: building and hauling are slower."),
    "maritime": dict(name="Maritime", priority=70, tags=["c:is_beach", "c:is_ocean", "c:is_stony_shores", "c:is_mushroom"],
                     strain="Storms and pirates: coastal raids are likelier."),
    "cold": dict(name="Cold", priority=80, tags=["c:is_taiga", "c:is_snowy", "c:is_cold/overworld"],
                 strain="Short growing season: more food must be stored."),
    "temperate": dict(name="Temperate", priority=1000, tags=[], strain="No special strain."),
}

FORMS = {
    # nation-form translation key suffix -> English. "%s" is the faction's name.
    "kingdom": "Kingdom of %s", "jarldom": "Jarldom of %s", "shogunate": "Shogunate of %s",
    "throne": "Throne of %s", "sapa": "Realm of the Sapa of %s", "polis": "Polis of %s",
    "serene_republic": "Most Serene Republic of %s", "clan": "Clan %s", "holy_lordship": "Holy Lordship of %s",
    "prince_bishopric": "Prince-Bishopric of %s", "free_mining_town": "Free Mining Town of %s",
    "order_state": "Order State of %s", "sultanate": "Sultanate of %s",
}

GOVERNMENTS = {
    "monarchy": dict(
        name="Monarchy", ruler="King", rulerFemale="Queen", basis="basis-monarchy",
        model="Angevin England", period="c. 1150-1300",
        decisionIntervalDays=2, acceptanceThreshold=5.0, successionChance=0.008, allowedTreaties=[],
        climates={"temperate": 2.0}, otherClimates=0.5,
        stylePacks=["Medieval Oak", "Medieval Spruce", "Medieval Dark Oak", "Medieval Birch"], forcedStylePacks=[],
        nameForms=["kingdom"], succession="hereditary",
        offices={"steward": "Steward", "works": "Master of Works", "marshal": "Constable", "envoy": "Chancellor",
                 "spiritual": "Royal chaplain"},
        stats=dict(stability=60, legitimacy=65, authority=70),
        personalityNudge={"proud": 0.3, "expansionist": 0.2},
        institutions=[
            ("royal_decrees", "Royal Decrees", "Decrees go out under the Chancellor's seal.", "S2"),
            ("fealty", "Fealty", "Vassal settlements owe 40 days of levy service a year, or scutage instead.", "S4"),
            ("royal_progress", "Royal Progress", "The ruler travels to a settlement; its morale rises.", "S1"),
            ("baronial_council", "Baronial Council", "Levies and taxes above the usual need the barons' counsel.", "S6"),
            ("demesne_labour", "Demesne Labour", "Unfree tenants owe work on the lord's land.", "S5"),
            ("ransom", "Ransom", "Captured nobles go home for a ransom agreed through diplomacy.", "S7"),
        ],
        strengths=["High Stability under a legitimate ruler", "Feudal levies", "Prestige from castles"],
        weaknesses=["Succession crises", "Vassal service is limited and vassals can rebel", "Slow reform"],
        captiveLabor=None,
    ),
    "jarldom": dict(
        name="Jarldom", ruler="Jarl", rulerFemale="Jarl", basis="basis-jarldom",
        model="Viking-Age Norway and Iceland", period="c. 900-1050",
        decisionIntervalDays=3, acceptanceThreshold=4.0, successionChance=0.012,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "defensive_pact", "alliance", "marriage_alliance"],
        climates={"cold": 2.0, "frozen": 2.0, "maritime": 1.5}, otherClimates=0.5,
        stylePacks=["Nordic Spruce"], forcedStylePacks=["Nordic Spruce"],
        nameForms=["jarldom"], succession="thing_confirmed",
        offices={"steward": "Steward of the hall", "works": "Shipwright", "marshal": "Captain of the retinue",
                 "envoy": "Lawspeaker", "spiritual": "Skald"},
        stats=dict(stability=50, legitimacy=55, authority=45),
        personalityNudge={"expansionist": 0.3, "proud": 0.2},
        institutions=[
            ("the_thing", "The Thing", "A seasonal assembly approves laws, settles feuds and can reject the jarl.", "S1"),
            ("lawspeaker", "Lawspeaker", "Proclaims the law at the Thing.", "S1"),
            ("retinue", "The Retinue", "Armed companions of the jarl; they fight well while the hall is fed.", "S3"),
            ("ship_levy", "Ship Levy", "Coastal settlements supply a ship and crew (Viking-Age date debated).", "S2"),
            ("skald", "Skald", "Court poetry in praise of the ruler raises Legitimacy and Influence.", "S4"),
            ("feud_compensation", "Feud Compensation", "Killings and insults can be settled by payment instead of war.", "S5"),
            ("thralls", "Thralls", "War captives work farms; they can be freed at any time.", "S7"),
        ],
        strengths=["Strong guards", "Sea mobility", "Feuds settled by compensation"],
        weaknesses=["Authority depends on the Thing", "Winter scarcity", "Settled neighbours distrust raiders"],
        captiveLabor=dict(work="farm", jobs=["farmer"], exits=["manumission", "ransom", "exchange"]),
    ),
    "shogunate": dict(
        name="Shogunate", ruler="Shogun", rulerFemale="Shogun", basis="basis-shogunate",
        model="Tokugawa Japan", period="1603-1868",
        decisionIntervalDays=5, acceptanceThreshold=8.0, successionChance=0.004,
        allowedTreaties=["trade_agreement", "non_aggression", "defensive_pact"],
        climates={"highland": 1.5, "temperate": 1.5}, otherClimates=0.5,
        stylePacks=["Pagoda"], forcedStylePacks=[],
        nameForms=["shogunate"], succession="hereditary_ceremonial",
        offices={"steward": "Finance magistrate", "works": "Works magistrate", "marshal": "Senior retainer",
                 "envoy": "Elder councillor", "spiritual": "Temples and shrines magistrate"},
        stats=dict(stability=70, legitimacy=60, authority=65),
        personalityNudge={"isolationist": 0.5, "proud": 0.2},
        institutions=[
            ("alternate_attendance", "Alternate Attendance", "Vassal leaders live part of each year at the capital and leave their families there.", "S1"),
            ("rice_assessment", "Rice Assessment", "Taxes and levies are set by each domain's assessed farm output.", "S2"),
            ("elder_council", "Elder Council", "Four or five elders oversee vassals, foreign affairs and the magistrates.", "S3"),
            ("magistrates", "Magistrates", "Finance, works and temple magistrates run the domains.", "S4"),
            ("closed_ports", "Closed Ports", "Foreign trade only through designated partners.", "S5"),
            ("status_order", "Status Order", "Warrior status is hereditary; warriors may not trade or own land.", "S6"),
        ],
        strengths=["Long internal peace", "Firm control of vassals", "High craftsmanship"],
        weaknesses=["Guards may not take trade work", "Merchants have low status", "Isolation slows foreign research"],
        captiveLabor=None,
    ),
    "pharaonic_throne": dict(
        name="Pharaonic Throne", ruler="Pharaoh", rulerFemale="Pharaoh", basis="basis-pharaonic_throne",
        model="Old Kingdom Egypt", period="c. 2575-2130 BCE",
        decisionIntervalDays=4, acceptanceThreshold=7.0, successionChance=0.005,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "defensive_pact", "alliance", "marriage_alliance"],
        climates={"arid": 2.0, "savanna": 1.2}, otherClimates=0.5,
        stylePacks=["Desert Oasis"], forcedStylePacks=[],
        nameForms=["throne"], succession="hereditary",
        offices={"steward": "Treasury overseer", "works": "Overseer of Works", "marshal": "General",
                 "envoy": "Vizier", "spiritual": "High priest"},
        stats=dict(stability=60, legitimacy=70, authority=75),
        personalityNudge={"proud": 0.4, "pious": 0.2},
        institutions=[
            ("inundation_corvee", "Inundation Corvee", "In the flood season, rotating crews work on Great Works for rations.", "S3"),
            ("vizier", "The Vizier", "The highest official runs the treasury, granaries, courts and royal works.", "S2"),
            ("nome_governors", "Nome Governors", "Each settlement has a governor who also feeds it in famine.", "S3"),
            ("ration_economy", "Ration Economy", "Wages are paid in food.", "S4"),
            ("flood_measure", "Flood Measure", "The yearly flood height sets the harvest in river lands.", "S4"),
            ("temple_exemption", "Temple Exemption", "Temple servants are exempt from the corvee.", "S5"),
            ("crown_estate_captives", "Captives on Crown Estates", "War captives work crown estates (a scholarly inference).", "S5"),
        ],
        strengths=["Enormous project capacity", "Efficient administration", "Lasting Legitimacy from monuments"],
        weaknesses=["Monuments consume vast food", "A poor flood year causes unrest", "Heavy dependence on the Vizier"],
        captiveLabor=dict(work="farm", jobs=["farmer"], exits=["exchange"]),
    ),
    "sapa_empire": dict(
        name="Sapa Empire", ruler="Sapa", rulerFemale="Sapa", basis="basis-sapa_empire",
        model="Inca Empire", period="15th-early 16th century",
        decisionIntervalDays=3, acceptanceThreshold=6.0, successionChance=0.006,
        allowedTreaties=["open_borders", "non_aggression", "defensive_pact", "alliance", "marriage_alliance"],
        climates={"highland": 2.0}, otherClimates=0.5,
        stylePacks=["Incan", "Lost Mesa City"], forcedStylePacks=[],
        nameForms=["sapa"], succession="hereditary",
        offices={"steward": "Quipu-keeper", "works": "Road warden", "marshal": "General",
                 "envoy": "Royal envoy", "spiritual": "High priest"},
        stats=dict(stability=65, legitimacy=65, authority=80),
        personalityNudge={"expansionist": 0.3},
        institutions=[
            ("labour_tribute", "Labour Tribute", "Citizens owe turns of work on roads, storehouses and state fields.", "S1"),
            ("storehouse_network", "Storehouse Network", "State storehouses feed settlements in famine.", "S1"),
            ("relay_runners", "Royal Roads and Relay Runners", "Messages and envoys travel fast.", "S1"),
            ("quipu_keeper", "Quipu-keeper", "Knotted-cord accounts mean fewer stockouts.", "S3"),
            ("no_internal_market", "No Internal Market", "No markets or money inside the realm; trade is state to state.", "S1"),
            ("inspectors", "Inspectors", "Independent inspectors check censuses and officials.", "S2"),
            ("mitma", "Resettlement (Mitma)", "Conquered communities are moved among loyal settlements.", "S4"),
        ],
        strengths=["Famine resilience", "Great infrastructure", "Fast communication"],
        weaknesses=["No market pricing", "Depends on central command", "Losing the capital is a severe shock"],
        captiveLabor=None,
    ),
    "polis": dict(
        name="Polis", ruler="Leading Strategos", rulerFemale="Leading Strategos", basis="basis-polis",
        model="Classical Athens", period="5th-4th century BCE",
        # Decision numbers equal the Phase-1 "council" that old saves migrate to (WorldStateJson schema 2), so migrated
        # nations negotiate as before. Phase 1 keeps the random leader change; Phase 2 replaces it with the yearly election.
        decisionIntervalDays=5, acceptanceThreshold=8.0, successionChance=0.004,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "research_exchange", "defensive_pact", "alliance"],
        climates={"savanna": 1.5, "maritime": 1.5, "temperate": 1.2}, otherClimates=0.5,
        stylePacks=["Ancient Athens"], forcedStylePacks=[],
        nameForms=["polis"], succession="elected_yearly",
        offices={"steward": "Treasurers", "works": "Works commissioners", "marshal": "Generals",
                 "envoy": "Envoys", "spiritual": "Festival sponsors"},
        stats=dict(stability=55, legitimacy=75, authority=30),
        personalityNudge={"scholarly": 0.5, "mercantile": 0.2},
        institutions=[
            ("assembly", "The Assembly", "Citizens vote on war, peace and treaties.", "S1"),
            ("sortition", "Sortition", "Council seats are filled by lot, so skill varies.", "S1"),
            ("elected_generals", "Elected Generals", "Ten generals are elected yearly; the most-elected leads.", "S2"),
            ("ostracism", "Ostracism", "A vote can send a leader or councillor away for ten years.", "S3"),
            ("liturgies", "Liturgies", "Wealthy citizens fund ships and festivals for prestige.", "S4"),
            ("metics", "Resident Foreigners", "Immigrants live and work in the city without the vote and pay a residence tax.", "S6"),
            ("laurion_mines", "State Mines", "War captives work the state mines; mine income funds the fleet.", "S7"),
        ],
        strengths=["Research and education", "Trade", "High Legitimacy"],
        weaknesses=["Slow and volatile decisions", "Lot-chosen officials may be unskilled", "Demagogues"],
        captiveLabor=dict(work="mine", jobs=["miner"], exits=["ransom", "exchange"]),
    ),
    "merchant_republic": dict(
        name="Merchant Republic", ruler="Doge", rulerFemale="Doge", basis="basis-merchant_republic",
        model="Republic of Venice", period="c. 1310-1500",
        decisionIntervalDays=3, acceptanceThreshold=6.0, successionChance=0.006,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "research_exchange", "defensive_pact", "alliance"],
        climates={"maritime": 2.0}, otherClimates=0.5,
        stylePacks=["Colonial", "Urban Birch", "Urban Savanna"], forcedStylePacks=[],
        nameForms=["serene_republic"], succession="elected_life",
        offices={"steward": "Treasury officials", "works": "Lord of the Arsenal", "marshal": "Hired captain-general",
                 "envoy": "Great Council envoy", "spiritual": "Patriarch"},
        stats=dict(stability=65, legitimacy=60, authority=35),
        personalityNudge={"mercantile": 0.6},
        institutions=[
            ("doge_election", "Doge Election", "Rounds of lot and vote choose a Doge for life: slow but hard to capture.", "S1"),
            ("great_council", "Great Council", "Major decisions need the Great Council.", "S1"),
            ("council_of_ten", "Council of Ten", "Guards the regime against plots: counter-espionage and Stability.", "S3"),
            ("arsenal", "The Arsenal", "A state shipyard and arms works builds fast.", "S4"),
            ("state_convoys", "State Convoys", "State-owned trade routes are auctioned to merchant citizens.", "S5"),
            ("hired_companies", "Hired Companies", "Land wars are fought by hired captains paid from the treasury.", "S6"),
        ],
        strengths=["Best trade and treasury income", "Durable institutions"],
        weaknesses=["A weak Doge", "Oligarchy lowers Popular Support", "Costly land wars"],
        captiveLabor=None,
    ),
    "clan_chiefdom": dict(
        name="Clan Chiefdom", ruler="Chief", rulerFemale="Chief", basis="basis-clan_chiefdom",
        model="Gaelic Ireland", period="c. 1250-1600",
        decisionIntervalDays=2, acceptanceThreshold=4.0, successionChance=0.012,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "defensive_pact", "alliance", "marriage_alliance"],
        climates={"highland": 1.5, "cold": 1.5}, otherClimates=0.5,
        stylePacks=["Caledonia"], forcedStylePacks=[],
        nameForms=["clan"], succession="tanistry",
        offices={"steward": "Steward of herds", "works": "Master builder", "marshal": "War leader",
                 "envoy": "Brehon", "spiritual": "Poet"},
        stats=dict(stability=50, legitimacy=55, authority=50),
        personalityNudge={"proud": 0.3, "isolationist": 0.2},
        institutions=[
            ("tanistry", "Tanistry", "An heir is named from the ruling kin while the chief lives; rivals may contest.", "S1"),
            ("brehon_judges", "Brehon Judges", "Compensation settles disputes instead of feud.", "S2"),
            ("poet", "The Poet", "Praise or satire shifts Legitimacy, a rival's too.", "S4"),
            ("cattle_wealth", "Cattle Wealth", "Herds count as wealth; cattle raids are low-level hostility.", "S4"),
            ("fosterage", "Fosterage", "Children fostered with allies bind families together (platonic only).", "S4"),
        ],
        strengths=["Strong Loyalty", "Home-terrain defence", "Cheap levies"],
        weaknesses=["Feuds", "Weak centralisation", "Contested succession"],
        captiveLabor=None,
    ),
    "holy_lordship": dict(
        name="Holy Lordship", ruler="Holy Lord", rulerFemale="Holy Lady", basis="basis-holy_lordship",
        model="Classic-period Maya city-states", period="c. 250-900 CE",
        decisionIntervalDays=3, acceptanceThreshold=6.0, successionChance=0.008,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "defensive_pact", "alliance", "marriage_alliance"],
        climates={"tropical": 2.0}, otherClimates=0.5,
        stylePacks=["Jungle Treehouse", "Dark Oak Treehouse"], forcedStylePacks=[],
        nameForms=["holy_lordship"], succession="dual_mode",
        offices={"steward": "Treasurer of tribute", "works": "Master of works", "marshal": "War captain",
                 "envoy": "Council of lineage heads", "spiritual": "Scribe of records"},
        stats=dict(stability=55, legitimacy=70, authority=70),
        personalityNudge={"pious": 0.3, "proud": 0.3},
        institutions=[
            ("divine_kingship", "Divine Kingship", "High Authority; Legitimacy rises and falls with victories and monuments.", "S1"),
            ("council_rule", "Council Rule", "After a crisis, rule passes to the council house: slower but steadier.", "S1"),
            ("subordinate_lords", "Subordinate Lords", "Lesser lords (sajal) govern secondary settlements.", "S4"),
            ("monument_records", "Monument Records", "Reigns and captures recorded on monuments raise Legitimacy.", "S5"),
        ],
        strengths=["Strong Legitimacy in good times", "A stabilising council mode"],
        weaknesses=["Legitimacy collapses when a divine king fails", "Frequent wars between cities", "Tropical disease strain"],
        captiveLabor=None,
    ),
    "ecclesiastical_principality": dict(
        name="Ecclesiastical Principality", ruler="Prince-Bishop", rulerFemale="Prince-Abbess",
        basis="basis-ecclesiastical_principality",
        model="Prince-bishoprics of the Holy Roman Empire", period="13th-16th century",
        decisionIntervalDays=4, acceptanceThreshold=7.0, successionChance=0.005,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "defensive_pact", "alliance"],
        climates={}, otherClimates=1.0,
        stylePacks=["Medieval Oak", "Medieval Dark Oak", "Ancient Athens"], forcedStylePacks=[],
        nameForms=["prince_bishopric"], succession="chapter_election",
        offices={"steward": "Almoner and treasurer", "works": "Cathedral works master", "marshal": "Advocate (Vogt)",
                 "envoy": "Chapter envoy", "spiritual": "Cathedral chapter"},
        stats=dict(stability=70, legitimacy=70, authority=55),
        personalityNudge={"pious": 0.6},
        institutions=[
            ("chapter_election", "Chapter Election", "The cathedral chapter elects the ruler: no dynasty, no heir crises.", "S1"),
            ("tithes", "Tithes", "A tenth of income funds the treasury, the clergy and the poor.", "S3"),
            ("church_estates", "Church Estates", "Church lands with labour dues are the realm's base.", "S4"),
            ("almonry", "Almonry", "Charity eases unhappiness, above all in famine.", "S3"),
            ("lay_advocate", "Lay Advocate", "A lay protector (Vogt) leads the armed men and holds the courts.", "S2"),
        ],
        strengths=["High unity", "Orderly succession", "Charitable relief"],
        weaknesses=["Small army that relies on the Advocate", "Tension with neighbours of other faiths"],
        captiveLabor=None,
    ),
    "mining_free_town": dict(
        name="Mining Free Town", ruler="Mintmaster", rulerFemale="Mintmistress", basis="basis-mining_free_town",
        model="Kutna Hora", period="c. 1300-1547",
        decisionIntervalDays=3, acceptanceThreshold=6.0, successionChance=0.006,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "research_exchange", "defensive_pact", "alliance"],
        climates={"highland": 1.5, "subterranean": 2.0}, otherClimates=0.5,
        stylePacks=["Cavern", "Stalactite Caves"], forcedStylePacks=[],
        nameForms=["free_mining_town"], succession="council_election",
        offices={"steward": "Mint treasurer", "works": "Mine master", "marshal": "Town captain",
                 "envoy": "Burgher council envoy", "spiritual": "Guild chaplain"},
        stats=dict(stability=55, legitimacy=55, authority=40),
        personalityNudge={"mercantile": 0.4},
        institutions=[
            ("mining_freedom", "Mining Freedom", "Citizens and companies stake claims and pay a royalty share to the treasury.", "S5"),
            ("mining_court", "Mining Court", "A court of the royal official and sworn assessors settles mining disputes.", "S5"),
            ("mint", "The Mint", "Mined ore becomes emerald coinage (emeralds stand in for silver).", "S1"),
            ("ore_depletion", "Ore Depletion and Flooding", "Deep mines flood and thin out unless kept pumped.", "S1"),
            ("mine_wages", "Mine Wages", "Miners work for wages that must be paid on time.", "S5"),
        ],
        strengths=["Wealth", "Minting", "Smelting"],
        weaknesses=["Depends on ore", "Must import food", "Boom and bust"],
        captiveLabor=None,
    ),
    "military_order_state": dict(
        name="Military Order State", ruler="Grand Master", rulerFemale="Grand Master", basis="basis-military_order_state",
        model="The Teutonic Order in Prussia", period="c. 1230-1525",
        decisionIntervalDays=3, acceptanceThreshold=7.0, successionChance=0.005,
        allowedTreaties=["non_aggression", "defensive_pact", "alliance"],
        climates={"cold": 1.5}, otherClimates=0.6,
        stylePacks=["Fortress"], forcedStylePacks=[],
        nameForms=["order_state"], succession="chapter_election",
        offices={"steward": "Treasurer", "works": "Drapier", "marshal": "Marshal",
                 "envoy": "Grand Commander", "spiritual": "Hospitaller"},
        stats=dict(stability=65, legitimacy=60, authority=70),
        personalityNudge={"expansionist": 0.4, "pious": 0.3},
        institutions=[
            ("chapter_election", "Chapter Election", "The chapter elects the Grand Master: no dynasty.", "S1"),
            ("officer_seats", "Officer Seats", "Grand Commander, Marshal, Hospitaller, Drapier and Treasurer form the council.", "S1"),
            ("commanderies", "Commanderies", "Each settlement is a fortified house under a commander.", "S1"),
            ("recruitment", "Recruitment", "Members join from outside; guard strength grows by recruits.", "S2"),
            ("conquest_conversion", "Conquest and Conversion", "Conquered settlements face conversion pressure (with the Religion module).", "S3"),
        ],
        strengths=["Elite guards", "Strong castles", "Orderly succession"],
        weaknesses=["Depends on outside recruits", "Rigid hierarchy", "Hostile neighbours"],
        captiveLabor=None,
    ),
    "sultanate": dict(
        name="Sultanate", ruler="Sultan", rulerFemale="Sultana", basis="basis-sultanate",
        model="Ottoman Empire", period="15th-16th century",
        decisionIntervalDays=3, acceptanceThreshold=6.0, successionChance=0.006,
        allowedTreaties=["open_borders", "trade_agreement", "non_aggression", "defensive_pact", "alliance", "marriage_alliance"],
        climates={"arid": 1.5, "temperate": 1.2, "maritime": 1.2}, otherClimates=0.5,
        stylePacks=["Desert Oasis"], forcedStylePacks=[],
        nameForms=["sultanate"], succession="open_dynastic",
        offices={"steward": "Chief treasurer", "works": "Chief architect", "marshal": "Commander of the Janissaries",
                 "envoy": "Grand Vizier", "spiritual": "Chief religious authority"},
        stats=dict(stability=60, legitimacy=65, authority=75),
        personalityNudge={"expansionist": 0.4, "pious": 0.2},
        institutions=[
            ("jizya", "Jizya", "Adult men of a protected religion pay a per-head tax; the poor, elderly, women and religious functionaries are exempt.", "S1"),
            ("devshirme", "Devshirme Levy", "A periodic levy draws subject-faith citizens, as they come of age, into Janissary or palace training.", "S3"),
            ("janissaries", "Janissary Corps", "Salaried elite guards whose Loyalty depends on pay.", "S4"),
            ("rulers_fifth", "The Ruler's Fifth", "One fifth of war captives goes to the ruler and feeds the Janissary corps.", "S4"),
            ("timar", "Timar Grants", "Settlement revenues are granted to cavalry commanders for service.", "S5"),
            ("divan", "The Divan", "The Grand Vizier presides over the imperial council.", "S7"),
            ("communal_autonomy", "Communal Autonomy", "Protected religious communities run their own affairs.", "S8"),
        ],
        strengths=["Elite standing infantry", "Steady revenue from protected communities", "Trained administrators"],
        weaknesses=["The levy breeds resentment", "Conversion erodes jizya revenue", "Janissary Loyalty must be paid for"],
        captiveLabor=None,
    ),
}

# Spec 1.3: at least 16, each with a benefit and a drawback (Rule 9). Effects are keys the simulation reads in later
# phases; Phase 1 applies stability/legitimacy/authority/warSupport to the starting stats and shows the rest.
GOV_TRAITS = {
    "bureaucratic": dict(name="Bureaucratic", weight=1.0, benefit="Steady resource management; fewer stockouts",
                         drawback="Slower decisions", benefits={"stockouts": -0.25}, drawbacks={"decisionDays": 1},
                         governments={"pharaonic_throne": 3, "sapa_empire": 3, "shogunate": 3}),
    "militaristic": dict(name="Militaristic", weight=1.0, benefit="Faster guard training; more war support",
                         drawback="Lower happiness; neighbours more wary", benefits={"guardTraining": 0.25, "warSupport": 10},
                         drawbacks={"happiness": -0.5, "neighbourOpinion": -5},
                         governments={"military_order_state": 3, "jarldom": 2}),
    "mercantile": dict(name="Mercantile", weight=1.0, benefit="Better prices; more trade contracts",
                       drawback="Unrest if trade drops", benefits={"tradePrice": 0.1}, drawbacks={"tradeDropUnrest": 1},
                       governments={"merchant_republic": 3}, climates={"maritime": 2}),
    "seafaring": dict(name="Seafaring", weight=1.0, benefit="Resists pirate raids; sea trade routes",
                      drawback="Weaker inland", benefits={"pirateResistance": 0.3}, drawbacks={"inlandDefense": -0.1},
                      governments={"jarldom": 3, "merchant_republic": 3}, climates={"maritime": 2}),
    "agrarian": dict(name="Agrarian", weight=1.0, benefit="Food surplus", drawback="Slower industry",
                     benefits={"food": 0.15}, drawbacks={"production": -0.1},
                     governments={"pharaonic_throne": 2}, climates={"temperate": 1.5, "savanna": 1.5}),
    "industrious": dict(name="Industrious", weight=1.0, benefit="Faster building and crafting", drawback="Higher fatigue",
                        benefits={"buildSpeed": 0.15}, drawbacks={"happiness": -0.3},
                        governments={"mining_free_town": 3, "shogunate": 2}),
    "enlightened": dict(name="Enlightened", weight=1.0, benefit="Faster research", drawback="Weaker military",
                        benefits={"researchSpeed": 0.2}, drawbacks={"guardStrength": -0.1}, governments={"polis": 3}),
    "pious": dict(name="Pious", weight=1.0, benefit="Unity and festival morale", drawback="Slower research",
                  benefits={"stability": 5, "festivalMorale": 0.2}, drawbacks={"researchSpeed": -0.1},
                  governments={"ecclesiastical_principality": 3, "holy_lordship": 2}),
    "frugal": dict(name="Frugal", weight=1.0, benefit="Low upkeep", drawback="Less prestige",
                   benefits={"upkeep": -0.15}, drawbacks={"legitimacy": -5}, governments={"clan_chiefdom": 3}),
    "grandiose": dict(name="Grandiose", weight=1.0, benefit="Monuments give Legitimacy", drawback="High upkeep",
                      benefits={"monumentLegitimacy": 0.5}, drawbacks={"upkeep": 0.15},
                      governments={"pharaonic_throne": 3, "holy_lordship": 2}),
    "isolationist": dict(name="Isolationist", weight=1.0, benefit="Internal stability", drawback="Fewer treaties",
                         benefits={"stability": 8}, drawbacks={"treatyChance": -0.3}, governments={"shogunate": 3}),
    "expansionist": dict(name="Expansionist", weight=1.0, benefit="New settlements founded faster", drawback="Border tensions",
                         benefits={"foundingSpeed": 0.25}, drawbacks={"neighbourOpinion": -5},
                         governments={"military_order_state": 2, "sapa_empire": 2}),
    "corrupt": dict(name="Corrupt", weight=0.25, benefit="Skimmed funds pay for bribes", drawback="Lost income; Legitimacy decays",
                    benefits={"bribeFund": 0.05}, drawbacks={"income": -0.1, "legitimacyDecay": 0.1}),
    "hardy": dict(name="Hardy", weight=1.0, benefit="Climate strain halved", drawback="Slower population growth",
                  benefits={"climateStrain": -0.5}, drawbacks={"growth": -0.1}, climates={"frozen": 3, "highland": 2}),
    "tolerant": dict(name="Tolerant", weight=1.0, benefit="Immigrants and refugees settle in quickly",
                     drawback="Conservative factions object", benefits={"immigration": 0.25}, drawbacks={"conservativeOpinion": -5},
                     governments={"polis": 2, "merchant_republic": 2}),
    "honor_bound": dict(name="Honor-bound", weight=1.0, benefit="Treaties rarely broken; Trust bonus",
                        drawback="Cannot break treaties even when useful", benefits={"trust": 10}, drawbacks={"canBreakTreaties": -1},
                        governments={"shogunate": 2, "clan_chiefdom": 2}),
}

# Spec 1.4: at least 12 personal traits; pairs in "excludes" never roll together.
LEADER_TRAITS = {
    "wise": dict(name="Wise", benefit="Better decisions in every ministry", drawback="Slow to act",
                 benefits={"seatBonus": 0.1}, drawbacks={"decisionDays": 1}),
    "brave": dict(name="Brave", benefit="Raises war support and guard morale", drawback="Takes risky wars",
                  benefits={"warSupport": 10}, drawbacks={"riskTaking": 0.2}, excludes=["cautious"]),
    "greedy": dict(name="Greedy", benefit="Drives hard bargains", drawback="Neighbours trust them less",
                   benefits={"tradePrice": 0.05}, drawbacks={"trust": -5}, excludes=["generous"]),
    "cruel": dict(name="Cruel", benefit="Feared: fewer revolts", drawback="Lower happiness and Legitimacy",
                  benefits={"revoltRisk": -0.2}, drawbacks={"happiness": -0.5, "legitimacy": -5}, excludes=["generous"]),
    "charismatic": dict(name="Charismatic", benefit="Higher Legitimacy and Influence", drawback="Personal rule: succession shock",
                        benefits={"legitimacy": 8, "influence": 0.1}, drawbacks={"successionShock": 0.2}),
    "paranoid": dict(name="Paranoid", benefit="Hard to plot against", drawback="Distrusts everyone",
                     benefits={"plotResistance": 0.3}, drawbacks={"treatyChance": -0.2}, excludes=["honorable"]),
    "honorable": dict(name="Honorable", benefit="Trusted by others", drawback="Keeps bad bargains",
                      benefits={"trust": 10}, drawbacks={"canBreakTreaties": -1}, excludes=["cunning", "paranoid"]),
    "cunning": dict(name="Cunning", benefit="Better deals and intrigue", drawback="Others are wary",
                    benefits={"tradePrice": 0.05, "plotResistance": 0.1}, drawbacks={"neighbourOpinion": -5}, excludes=["honorable"]),
    "pious_leader": dict(name="Pious", benefit="Unity among the faithful", drawback="Less patient with other faiths",
                         benefits={"stability": 5}, drawbacks={"otherFaithOpinion": -5}),
    "ambitious": dict(name="Ambitious", benefit="Pushes growth, projects and borders", drawback="Restless council",
                      benefits={"buildSpeed": 0.1, "expansionDrive": 0.1}, drawbacks={"stability": -5}, excludes=["cautious"]),
    "cautious": dict(name="Cautious", benefit="Avoids costly mistakes", drawback="Misses opportunities",
                     benefits={"riskTaking": -0.2}, drawbacks={"treatyChance": -0.1, "expansionDrive": -0.1}, excludes=["brave", "ambitious"]),
    "generous": dict(name="Generous", benefit="Loved by citizens and guards", drawback="Drains the treasury",
                     benefits={"happiness": 0.5, "loyalty": 5}, drawbacks={"upkeep": 0.1}, excludes=["greedy", "cruel"]),
}

# Government Phase 3 (design section 16): how much each leader trait favours a ministry when the leader arbitrates
# between the council's plans. Leader traits are personal and fictional (spec 01 section 1.4), so these are game
# design, not historical claims. A missing ministry counts as 1.
LEADER_MINISTRIES = {
    "brave": {"marshal": 1.3},
    "greedy": {"steward": 1.3, "spiritual": 0.8},
    "cruel": {"marshal": 1.2, "spiritual": 0.8},
    "charismatic": {"envoy": 1.2, "spiritual": 1.2},
    "paranoid": {"marshal": 1.3, "envoy": 0.7},
    "honorable": {"envoy": 1.2},
    "cunning": {"envoy": 1.3},
    "pious_leader": {"spiritual": 1.4},
    "ambitious": {"works": 1.3, "marshal": 1.1},
    "cautious": {"steward": 1.2, "marshal": 0.8},
    "generous": {"spiritual": 1.2, "steward": 0.9},
}

# Culture -> government weights (replaces the five Phase-1 Nations governments). A missing government has weight 0.
CULTURE_GOVERNMENTS = {
    "northfolk": {"jarldom": 4, "clan_chiefdom": 2, "military_order_state": 1, "monarchy": 1},
    "valeborn": {"monarchy": 4, "ecclesiastical_principality": 2, "merchant_republic": 1},
    "stonehold": {"military_order_state": 3, "mining_free_town": 3, "clan_chiefdom": 1, "monarchy": 1},
    "sunreach": {"pharaonic_throne": 3, "sultanate": 2, "polis": 2, "merchant_republic": 1},
    "jadecourt": {"shogunate": 3, "holy_lordship": 3, "sapa_empire": 2},
}

# Save migration (schema 1 -> 2): the five old government ids.
LEGACY_GOVERNMENTS = {
    "council": "polis", "monarchy": "monarchy", "merchant_republic": "merchant_republic",
    "theocracy": "ecclesiastical_principality", "tribal_chiefdom": "clan_chiefdom",
}

SUCCESSION_NAMES = {
    "hereditary": "Hereditary: an heir from the ruler's family",
    "thing_confirmed": "The Thing confirms a successor; challengers may contest",
    "hereditary_ceremonial": "Hereditary in the ruling house, confirmed by the ceremonial throne",
    "elected_yearly": "Yearly election of generals; the most-elected leads",
    "elected_life": "Elected for life by rounds of lot and vote",
    "tanistry": "Tanistry: an heir chosen from the kin during the chief's life",
    "dual_mode": "Royal heir under Divine Kingship; council choice under Council Rule",
    "chapter_election": "Elected by the chapter",
    "council_election": "Elected by the burgher council under the town charter",
    "open_dynastic": "Any son of the ruling house may succeed",
}

# Culture -> government-trait multipliers (spec 1.3: traits are weighted by culture and climate). Game-design weights,
# not historical claims; a missing trait has multiplier 1.
CULTURE_TRAITS = {
    "northfolk": {"seafaring": 2.0, "hardy": 1.5, "militaristic": 1.5},
    "valeborn": {"agrarian": 1.5, "pious": 1.2},
    "stonehold": {"industrious": 2.0, "hardy": 1.5, "frugal": 1.2},
    "sunreach": {"mercantile": 1.5, "grandiose": 1.5, "tolerant": 1.2},
    "jadecourt": {"bureaucratic": 1.5, "honor_bound": 1.5, "grandiose": 1.2},
}

# Council jobs (one MineColonies job per seat). The leader seat is the Regent in player colonies: the player is the
# sovereign (spec section 4), so the citizen in that seat stands in for them.
JOB_NAMES = {
    "leader": "Regent", "steward": "Councillor of the Treasury", "works": "Councillor of Works",
    "marshal": "Councillor of War", "envoy": "Councillor of Envoys", "spiritual": "Councillor of Culture",
}

# Government Phase 7 (design section 23; Historical Basis "Captive labour"): how governments without captive labour let
# captives go. Ransom and exchange are spec 01 section 3.4's general war exits (game rules), and the Monarchy's ransom
# culture is documented (Monarchy S7, S8). The Holy Lordship's documented captives end by exchange or release (Holy
# Lordship S5). Release is always possible and is not listed.
CAPTIVE_EXITS = {
    "holy_lordship": ["exchange"],
}
DEFAULT_CAPTIVE_EXITS = ["ransom", "exchange"]

# Government Phase 7 part 3b (design section 26, docs/government/institution-audit.md): whether each institution acts
# in play. "mechanic" = a rule of its own (policy, succession, event, captives, Sultanate, or since part 3c the rules
# in government/Institutions.java, design section 27); "office" = it is a council seat, whose holder's effectiveness E
# drives that ministry (design 16.1); "planned" = not in play yet; ("waits", "NN") = it needs Factions module NN. An
# institution missing here is "planned" (none since part 3c).
M = "mechanic"
INSTITUTION_STATUS = {
    "monarchy": {"royal_decrees": M, "ransom": M, "fealty": ("waits", "04"),
                 "royal_progress": M, "baronial_council": M, "demesne_labour": M},
    "jarldom": {"the_thing": M, "thralls": M, "lawspeaker": "office",
                "retinue": M, "ship_levy": M, "skald": M, "feud_compensation": M},
    "shogunate": {"alternate_attendance": M, "elder_council": "office", "magistrates": "office",
                  "rice_assessment": M, "closed_ports": M, "status_order": M},
    "pharaonic_throne": {"inundation_corvee": M, "crown_estate_captives": M, "vizier": "office",
                         "ration_economy": ("waits", "06"), "temple_exemption": ("waits", "07"),
                         "nome_governors": M, "flood_measure": M},
    "sapa_empire": {"labour_tribute": M, "no_internal_market": ("waits", "06"), "mitma": ("waits", "08"),
                    "storehouse_network": M, "relay_runners": M, "quipu_keeper": M, "inspectors": M},
    "polis": {"elected_generals": M, "ostracism": M, "liturgies": M, "laurion_mines": M,
              "assembly": M, "sortition": M, "metics": M},
    "merchant_republic": {"doge_election": M, "state_convoys": M,
                          "great_council": M, "council_of_ten": M, "arsenal": M, "hired_companies": M},
    "clan_chiefdom": {"tanistry": M, "fosterage": M, "brehon_judges": M, "poet": M, "cattle_wealth": M},
    "holy_lordship": {"divine_kingship": M, "council_rule": M, "monument_records": M, "subordinate_lords": M},
    "ecclesiastical_principality": {"chapter_election": M, "tithes": M, "lay_advocate": "office",
                                    "church_estates": M, "almonry": M},
    "mining_free_town": {"mining_freedom": M, "mint": ("waits", "06"), "mine_wages": ("waits", "06"),
                         "mining_court": M, "ore_depletion": M},
    "military_order_state": {"chapter_election": M, "recruitment": M, "officer_seats": "office",
                             "conquest_conversion": ("waits", "07"), "commanderies": M},
    "sultanate": {"jizya": M, "devshirme": M, "janissaries": M, "rulers_fifth": M,
                  "divan": "office", "communal_autonomy": ("waits", "07"), "timar": M},
}
FACTIONS_MODULES = {"03": "Territory and Borders", "04": "Balance of Power", "05": "Outposts", "06": "Emerald Economy",
                    "07": "Religion", "08": "Capital Settlements"}


def institution_body(gid, iid, src):
    """The data entry of one institution, with its status (design section 26)."""
    st = INSTITUTION_STATUS.get(gid, {}).get(iid, "planned")
    body = {"id": iid, "source": src, "status": st if isinstance(st, str) else st[0]}
    if not isinstance(st, str):
        body["module"] = st[1]
    return body


GOV_LANG = {
    "colonynations.gov.tab": "Government",
    "colonynations.gov.left_title": "Government",
    "colonynations.gov.menu.overview": "Overview",
    "colonynations.gov.menu.council": "Council: %1$s of %2$s seats filled",
    "colonynations.gov.menu.traits": "Traits",
    "colonynations.gov.menu.institutions": "Institutions",
    "colonynations.gov.menu.basis": "Historical basis",
    "colonynations.gov.menu.choose": "No government yet: choose one",
    "colonynations.gov.menu.nations": "Nations page",
    "colonynations.gov.open": "Open",
    "colonynations.gov.choose_btn": "Choose",
    "colonynations.gov.adopt_btn": "Adopt",
    "colonynations.gov.back_btn": "Back",
    "colonynations.gov.appoint_btn": "Appoint",
    "colonynations.gov.dismiss_btn": "Dismiss",
    "colonynations.gov.pick_btn": "Pick",
    "colonynations.gov.title.overview": "%1$s",
    "colonynations.gov.title.none": "No government",
    "colonynations.gov.title.council": "Council",
    "colonynations.gov.title.traits": "Traits",
    "colonynations.gov.title.institutions": "Institutions",
    "colonynations.gov.title.basis": "Historical basis",
    "colonynations.gov.title.choose": "Choose a government",
    "colonynations.gov.title.confirm": "Adopt %1$s?",
    "colonynations.gov.title.appoint": "Appoint: %1$s",
    "colonynations.gov.none_yet": "Your colony has no government yet. Choose one from the types that suit its style and climate.",
    "colonynations.gov.model": "Modelled on %1$s, %2$s.",
    "colonynations.gov.sovereign": "Ruler: you are the sovereign (%1$s).",
    "colonynations.gov.ruler": "Ruler: %1$s %2$s.",
    "colonynations.gov.climate": "Climate: %1$s. %2$s",
    "colonynations.gov.style": "Building style: %1$s.",
    "colonynations.gov.style_unknown": "Building style: unknown.",
    "colonynations.gov.stats": "Stability %1$s, Legitimacy %2$s, Authority %3$s.",
    "colonynations.gov.stats2": "Influence %1$s, War Support %2$s. Treasury: comes with the Emerald Economy module.",
    "colonynations.gov.succession": "Succession: %1$s.",
    "colonynations.gov.strengths": "Strengths: %1$s.",
    "colonynations.gov.weaknesses": "Weaknesses: %1$s.",
    "colonynations.gov.since": "Government since day %1$s.",
    "colonynations.gov.council_note": "Seats open with the Town Hall level: level 1 the Regent, 2 one ministry, 3 two, 4 three, 5 all five. Councillors work in the Town Hall.",
    "colonynations.gov.council_off": "Council jobs are turned off in the server config (government.councilJobs).",
    "colonynations.gov.seat": "%1$s (%2$s): %3$s",
    "colonynations.gov.seat_holder": "%1$s, %2$s %3$s / %4$s %5$s, effectiveness %6$s",
    "colonynations.gov.seat_vacant": "vacant",
    "colonynations.gov.seat_locked": "opens at Town Hall level %1$s",
    "colonynations.gov.no_candidates": "No unemployed adult citizen can take this seat. Free a citizen from their job first.",
    "colonynations.gov.candidate": "%1$s: %2$s %3$s, %4$s %5$s (effectiveness %6$s)",
    "colonynations.gov.trait_line": "%1$s. Benefit: %2$s. Drawback: %3$s.",
    "colonynations.gov.leader_traits": "Leader traits",
    "colonynations.gov.gov_traits": "Institutional traits",
    "colonynations.gov.no_leader_traits": "You are the sovereign, so your own choices stand in for leader traits.",
    "colonynations.gov.institution": "%1$s: %2$s",
    "colonynations.gov.institution_status": "%1$s: %2$s (%3$s)",
    "colonynations.gov.institution_status.mechanic": "in play",
    "colonynations.gov.institution_status.office": "a council seat",
    "colonynations.gov.institution_status.planned": "not in play yet",
    "colonynations.gov.institution_status.waits": "comes with the %1$s module",
    "colonynations.gov.basis_line": "The mechanics follow %1$s (%2$s). Every institution cites its sources in the Historical Basis appendix (docs/government/historical-basis.md, section %3$s).",
    "colonynations.gov.basis_departures": "Simplifications and fantasy departures are labelled in that appendix; nothing invented is presented as history.",
    "colonynations.gov.eligible_note": "These types suit your colony's style (%1$s) and climate (%2$s).",
    "colonynations.gov.all_note": "The server allows every government type (government.playerAnyGovernment).",
    "colonynations.gov.choice_line": "%1$s: modelled on %2$s.",
    "colonynations.gov.confirm_note": "You choose once; changing it later takes a reform (the Reform page: Influence, a council vote and a transition).",
    "colonynations.gov.adopted": "Your colony is now a %1$s.",
    "colonynations.gov.already": "Your colony already has a government. To change it, start a reform on the Reform page.",
    "colonynations.gov.not_eligible": "That government does not suit this colony.",
    "colonynations.gov.appointed": "%1$s now holds the %2$s seat.",
    "colonynations.gov.dismissed": "%1$s left the %2$s seat.",
    "colonynations.gov.cannot_appoint": "That citizen cannot take the seat (seat full or locked, or the citizen has a job).",
    "colonynations.gov.cannot_appoint_captive": "A captive holds no office.",
    "colonynations.gov.no_seat": "Nobody holds that seat.",
    "colonynations.gov.disabled": "The Government module is turned off in the server config.",
    "colonynations.gov.ai_council": "Council: %1$s",
    "colonynations.gov.ai_seat": "%1$s %2$s",
    "colonynations.gov.ai_government": "%1$s (modelled on %2$s). Ruler: %3$s %4$s.",
    "colonynations.gov.ai_traits": "Government traits: %1$s. Leader traits: %2$s.",
    "colonynations.ministry.leader": "Regent",
    # Government Phase 3: ministries drive the simulation (docs/government/design.md section 16).
    "colonynations.gov.council_effects": "Your council's effect now: Legitimacy target %1$s, War Support target %2$s, Influence %3$s a day.",
    "colonynations.gov.council_effects_note": "Effectiveness above 1.00 helps and below 1.00 hurts. An open seat left vacant counts 0.50; a seat the Town Hall has not opened counts 1.00.",
    "colonynations.gov.ai_focus": "Council course: %1$s, because %2$s (since day %3$s).",
    "colonynations.gov.ai_focus_none": "Council course: nothing pressing.",
    "colonynations.faction.history.council": "The council set its course: %1$s, because %2$s",
    "colonynations.command.government.council": "  Council: E %1$s. Focus: %2$s (%3$s, need %4$s, day %5$s)",
}

# Why an AI council chose its course (Ministries.need); shown after "because".
COUNCIL_REASONS = {
    "famine": "towns are starving",
    "food": "food stores are short",
    "housing": "towns are crowded",
    "threat": "a hostile neighbour is strong",
    "treaties": "few neighbours are bound by treaty",
    "morale": "spirits are low",
    "legitimacy": "the ruler's right to rule is questioned",
}


def write(data, lang, write_json):
    """Writes governments/, government_traits/, leader_traits/ and climates/ and their lang keys (called by gen_content)."""
    import os
    for key, text in FORMS.items():
        lang[f"colonynations.nationform.{key}"] = text.replace("%s", "%1$s")
    for m, text in MINISTRY_NAMES.items():
        lang[f"colonynations.ministry.{m}"] = text
    for seat, text in JOB_NAMES.items():
        lang[f"com.colonynations.job.council_{seat}"] = text
    for sid, text in SUCCESSION_NAMES.items():
        lang[f"colonynations.succession.{sid}"] = text
    lang.update(GOV_LANG)
    for num, name in FACTIONS_MODULES.items():
        lang[f"colonynations.factions_module.{num}"] = name
    for gid, table in INSTITUTION_STATUS.items():
        known = {i for i, _, _, _ in GOVERNMENTS[gid]["institutions"]}
        for iid in table:
            assert iid in known, f"INSTITUTION_STATUS: {gid} has no institution {iid}"
    for rid, text in COUNCIL_REASONS.items():
        lang[f"colonynations.council_reason.{rid}"] = text
    for cid, c in CLIMATES.items():
        write_json(os.path.join(data, "climates", cid + ".json"), {"priority": c["priority"], "tags": c["tags"]})
        lang[f"colonynations.climate.{cid}"] = c["name"]
        lang[f"colonynations.climate.{cid}.strain"] = c["strain"]
    for gid, g in GOVERNMENTS.items():
        body = {
            "decisionIntervalDays": g["decisionIntervalDays"], "acceptanceThreshold": g["acceptanceThreshold"],
            "successionChance": g["successionChance"], "allowedTreaties": g["allowedTreaties"],
            "basis": g["basis"], "climates": g["climates"], "otherClimates": g["otherClimates"],
            "stylePacks": g["stylePacks"], "forcedStylePacks": g["forcedStylePacks"], "nameForms": g["nameForms"],
            "succession": g["succession"], "stats": g["stats"], "personalityNudge": g["personalityNudge"],
            "institutions": [institution_body(gid, i, src) for i, _, _, src in g["institutions"]],
        }
        if g["captiveLabor"]:
            body["captiveLabor"] = g["captiveLabor"]
        else:
            body["captiveExits"] = CAPTIVE_EXITS.get(gid, DEFAULT_CAPTIVE_EXITS)
        # Capitals (spec 08 section 1.3): the capital-loss band, cited in Historical Basis 21.14 (tools/textgen/capitals.py).
        loss = capital_loss(gid)
        if loss:
            body["capitalLoss"] = loss
        write_json(os.path.join(data, "governments", gid + ".json"), body)
        p = f"colonynations.government.{gid}"
        lang[p] = g["name"]
        lang[p + ".ruler"] = g["ruler"]
        lang[p + ".ruler_female"] = g["rulerFemale"]
        lang[p + ".model"] = g["model"]
        lang[p + ".period"] = g["period"]
        lang[p + ".strengths"] = "; ".join(g["strengths"])
        lang[p + ".weaknesses"] = "; ".join(g["weaknesses"])
        for m in MINISTRIES:
            lang[f"colonynations.office.{gid}.{m}"] = g["offices"][m]
        for iid, name, desc, _ in g["institutions"]:
            lang[f"colonynations.institution.{gid}.{iid}"] = name
            lang[f"colonynations.institution.{gid}.{iid}.desc"] = desc
    for tid, t in GOV_TRAITS.items():
        body = {"weight": t["weight"], "benefits": t["benefits"], "drawbacks": t["drawbacks"],
                "governments": t.get("governments", {}), "climates": t.get("climates", {})}
        write_json(os.path.join(data, "government_traits", tid + ".json"), body)
        lang[f"colonynations.gov_trait.{tid}"] = t["name"]
        lang[f"colonynations.gov_trait.{tid}.benefit"] = t["benefit"]
        lang[f"colonynations.gov_trait.{tid}.drawback"] = t["drawback"]
    for tid, t in LEADER_TRAITS.items():
        body = {"weight": t.get("weight", 1.0), "benefits": t["benefits"], "drawbacks": t["drawbacks"],
                "excludes": t.get("excludes", [])}
        if tid in LEADER_MINISTRIES:
            body["ministries"] = LEADER_MINISTRIES[tid]
        write_json(os.path.join(data, "leader_traits", tid + ".json"), body)
        lang[f"colonynations.leader_trait.{tid}"] = t["name"]
        lang[f"colonynations.leader_trait.{tid}.benefit"] = t["benefit"]
        lang[f"colonynations.leader_trait.{tid}.drawback"] = t["drawback"]
