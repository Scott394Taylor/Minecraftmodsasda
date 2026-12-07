"""Religion module (spec 07; docs/religion/design.md section 2): the nine traditions, their state-religion governments,
clergy, missionary and apostle titles, building forms and codex text.

Every historical claim cites docs/religion/historical-basis.md (section 20 of the Historical Basis appendix) as
"basis-religion-<tradition> F<n>". tools/validate_data.py (religion_checks) and TraditionsContentTest fail on an anchor
or F id that does not exist there, on a missionary or apostle row for an ethnic tradition, and on a government without
exactly one state religion. Generic labels are invented display names (design 2.1), not history.
"""

import os

TYPES = ("universalizing", "ethnic", "mixed")


def _b(tradition, *ids):
    return f"basis-religion-{tradition} " + " ".join(ids)


TRADITIONS = {
    "latin_christianity": {
        "type": "universalizing",
        "name": "Latin Christianity",
        "generic": "the Western Church",
        "governments": {
            "monarchy": _b("latin_christianity", "F18", "F23"),
            "merchant_republic": _b("latin_christianity", "F27", "F28"),
            "ecclesiastical_principality": _b("latin_christianity", "F38", "F39"),
            "clan_chiefdom": _b("latin_christianity", "F44", "F45"),
            "mining_free_town": _b("latin_christianity", "F53"),
            "military_order_state": _b("latin_christianity", "F58", "F60"),
        },
        "clergy": {
            "default": ("parish_priest", "Parish priest", _b("latin_christianity", "F18")),
            "ecclesiastical_principality": ("canon", "Canon", _b("latin_christianity", "F39")),
            "military_order_state": ("priest_brother", "Priest-brother", _b("latin_christianity", "F60")),
        },
        "missionary": {
            "monarchy": ("friar", "Friar", _b("latin_christianity", "F7", "F8")),
            "merchant_republic": ("friar", "Friar", _b("latin_christianity", "F7", "F8")),
            "ecclesiastical_principality": ("friar", "Friar", _b("latin_christianity", "F7", "F8")),
            "clan_chiefdom": ("friar", "Friar", _b("latin_christianity", "F49")),
            "military_order_state": ("missionary_bishop", "Missionary bishop", _b("latin_christianity", "F61")),
        },
        "apostle": {
            "monarchy": ("apostle", "Apostle", _b("latin_christianity", "F5", "F6", "F8")),
            "merchant_republic": ("apostle", "Apostle", _b("latin_christianity", "F5", "F6", "F8")),
            "ecclesiastical_principality": ("mission_bishop", "Mission bishop", _b("latin_christianity", "F8")),
        },
        # Phase 5a part 2 (design 8.3): governments whose model documents religiously sanctioned war in the period.
        # The casus belli also needs a religious incident with the target or co-religionists under its rule (spec 07
        # section 5: never by religion alone). The Mining Free Town was a crusade's target (F53), so it gets none.
        "holyWar": {
            "monarchy": (None, _b("latin_christianity", "F25", "F26")),
            "merchant_republic": (None, _b("latin_christianity", "F36", "F37")),
            "ecclesiastical_principality": (None, _b("latin_christianity", "F8", "F43")),
            "military_order_state": (None, _b("latin_christianity", "F59", "F61", "F62")),
        },
        # Phase 5a part 4 (design 23): rites the clergy officiate in Colony Relations, only where a source read says so.
        # Weddings: banns by the priest, clandestine marriage forbidden (F3 c.51), matrimony a sacrament (F12); the Gaelic
        # clan chiefdom kept secular marriage (F47), so its weddings stay the household's. Funerals: parish burial (F18).
        "rites": {
            "wedding": (_b("latin_christianity", "F3", "F12"), {"clan_chiefdom": _b("latin_christianity", "F47")}),
            "funeral": (_b("latin_christianity", "F18"), {}),
        },
        "buildingForm": "parish_church",
        "compatibility": {"utraquism": 1.5},
        "codex": (
            "The Church of the Latin West in the high and late Middle Ages. Parish priests led the services, and after 1215 "
            "every adult had to confess once a year to their own parish priest and take communion at least at Easter (F3). "
            "Feast days of obligation meant Mass and no servile work (F9, F10); Lent was a 40-day fast (F11); a tenth of "
            "income was owed as tithe (F13). Six governments of this game practise it, each through its own institutions: "
            "the parish (England), the doge's chapel and the scuole (Venice), the cathedral chapter (prince-bishoprics), "
            "erenagh families and friaries (Gaelic Ireland), two confessions side by side (Kutná Hora) and the priest-brothers "
            "of a crusading order (Prussia). Friars and mission bishops carried it to new lands (F7, F8); 'apostle of' a "
            "people was an honour given afterwards to such founders, not an office (F5, F6). Sources: Historical Basis "
            "section 20.1."
        ),
    },
    "utraquism": {
        "type": "universalizing",
        "family": "latin_christianity",
        "name": "Utraquist (Hussite) confession",
        "generic": "the Chalice Church",
        "governments": {},
        "clergy": {"default": ("utraquist_priest", "Utraquist priest", _b("utraquism", "F53"))},
        # Phase 5a part 4 (design 23): the Utraquists kept the seven sacraments (F248), matrimony among them (F12).
        # Utraquist funerals: no source read, so none.
        "rites": {"wedding": (_b("utraquism", "F248", "F12"), {})},
        "missionary": {},
        "apostle": {},
        "buildingForm": "parish_church",
        "compatibility": {"latin_christianity": 1.5},
        "codex": (
            "The Utraquists of Bohemia gave communion in both kinds, bread and wine, to lay people (F53). The Compacts of "
            "Basel (1436) allowed it (F72), Rome declared them invalid in 1462, and the religious peace agreed at Kutná Hora "
            "in 1485 made them law there (F53). In this game it is the second confession of Mining Free Towns; how large the "
            "Utraquist share of Kutná Hora was after 1421 is not confirmed, so the starting share is a game number. "
            "Sources: Historical Basis section 20.2."
        ),
    },
    "norse": {
        "type": "ethnic",
        "name": "Pre-Christian Norse religion",
        "generic": "the Northern Faith",
        "governments": {"jarldom": _b("norse", "F73", "F75")},
        "clergy": {"default": ("godi", "Goði", _b("norse", "F76", "F77", "F78"))},
        "missionary": {},
        "apostle": {},
        "buildingForm": "hall_and_cult_house",
        "compatibility": {},
        "codex": (
            "The religion of Viking-Age Scandinavia had no separate priesthood: chieftains, the goðar, and householders led "
            "the rites (F76, F77, F78). Communal feasts, blót, were held at magnates' halls, sometimes beside a small fenced "
            "cult house (F77, F79, F82); whether a 'hof' was a temple is debated (F83). It did not seek converts (F75). "
            "Blót included animal sacrifice, and some sources report human sacrifice; this game records them here only "
            "(F76, F77, F89). The game's period ends with the conversion: Norway was converted by its kings from about 995, "
            "and Iceland's Althing chose baptism about 1000 (F73, F74). Sources: Historical Basis section 20.3."
        ),
    },
    "shinbutsu": {
        "type": "mixed",
        "name": "Buddhism and Shinto (Tokugawa Japan)",
        "generic": "the Temple and Shrine Way",
        "governments": {"shogunate": _b("shinbutsu", "F90", "F91", "F92")},
        "clergy": {"default": ("buddhist_parish_priest", "Buddhist parish priest", _b("shinbutsu", "F95")),
                   "shrine": ("negi", "Shrine priest (negi)", _b("shinbutsu", "F96"))},
        # Phase 5a part 4 (design 23): Buddhist parish priests performed death rites (F95); Edo shrine priests did not
        # officiate weddings (F107) and Buddhist clergy at Edo weddings are UNVERIFIED, so weddings stay the household's.
        "rites": {"funeral": (_b("shinbutsu", "F95"), {})},
        "missionary": {},
        "apostle": {},
        "buildingForm": "temple_and_shrine",
        "compatibility": {},
        "codex": (
            "In Edo-period Japan Buddhist temples and Shinto shrines were bound together: Buddhist monks served at most "
            "shrines, and major shrines had attached temples (F90, F91, F92). Every household was registered with a "
            "Buddhist temple, which performed its funerals and memorial rites, and changing sect was virtually impossible "
            "(F95). Christianity was banned and registration served to prove it (F95, F96). Buddhism is a universalizing "
            "religion and Shinto an ethnic one (F1), but the Tokugawa state sent no missionaries and banned travel abroad "
            "(F93, F94), so this game gives it none. Sources: Historical Basis section 20.4."
        ),
    },
    "egyptian": {
        "type": "ethnic",
        "name": "Ancient Egyptian religion (Old Kingdom)",
        "generic": "the Faith of the River",
        "governments": {"pharaonic_throne": _b("egyptian", "F111", "F116")},
        "clergy": {"default": ("wab_priest", "wꜥb priest", _b("egyptian", "F111", "F112")),
                   "senior": ("hem_netjer", "ḥm-nṯr (god's servant)", _b("egyptian", "F113"))},
        "missionary": {},
        "apostle": {},
        "buildingForm": "mud_brick_shrine",
        "compatibility": {},
        "codex": (
            "Old Kingdom Egypt served its gods through part-time priests: wꜥb priests and 'god's servants', with lector "
            "priests and ka-servants who kept the offering cult of the dead (F111-F115). Local shrines were small mud-brick "
            "buildings; walled precincts belonged to the royal sun and pyramid temples (F116-F119). Festivals such as the Wag "
            "and Sokar feasts are recorded (F120, F121), and royal decrees exempted temple staff from state labour (F125). "
            "Cattle were offered (F128); the retainer burials of the First Dynasty are outside this game's period (F129, "
            "F130). Whether it sought converts is not confirmed, so the game gives it no missionaries. Sources: Historical "
            "Basis section 20.5."
        ),
    },
    "inca": {
        "type": "ethnic",
        "imposed": True,
        "name": "Inca state religion",
        "generic": "the Sun Cult",
        "governments": {"sapa_empire": _b("inca", "F133", "F134")},
        "clergy": {"default": ("priest_of_the_sun", "Priest of the Sun", _b("inca", "F135")),
                   "high": ("villac_umu", "Villac umu", _b("inca", "F135", "F136"))},
        "missionary": {},
        "apostle": {},
        "buildingForm": "sun_temple",
        "compatibility": {},
        "codex": (
            "The Inca state cult of the Sun centred on a temple in Cusco built around a courtyard (F131, F132, F140), with a "
            "high priest the Spanish chroniclers call the villac umu (F135, F136). The empire imposed its gods on conquered "
            "peoples, brought their sacred objects (huacas) to Cusco and incorporated or suppressed their cults (F131, F133, "
            "F134, F148); no missionaries are described. The year was marked by festivals such as Inti Raymi and Capac Raymi "
            "(F143), and shrines were arranged on lines (ceques) around Cusco (F141, F142). The capacocha, which involved the "
            "killing of children, and llama offerings are recorded here only (F131, F149, F150). The local title of ordinary "
            "priests is not confirmed; 'Priest of the Sun' is a description. Sources: Historical Basis section 20.6."
        ),
    },
    "greek": {
        "type": "ethnic",
        "name": "Greek religion (Classical Athens)",
        "generic": "the Civic Gods",
        "governments": {"polis": _b("greek", "F151", "F153")},
        "clergy": {"default": ("hiereus", "Hiereus (priest)", _b("greek", "F153", "F154")),
                   "female": ("hiereia", "Hiereia (priestess)", _b("greek", "F153", "F154"))},
        "missionary": {},
        "apostle": {},
        "buildingForm": "temenos",
        "compatibility": {},
        "codex": (
            "In Classical Athens priests and priestesses served particular cults of the city (F153, F154); a temple stood in "
            "a sacred precinct with its altar outside (F158). The calendar was full of festivals, funded in part by wealthy "
            "citizens' liturgies (F159-F162), and the Mysteries at Eleusis initiated people from across the Greek world "
            "(F157, F165). New gods were admitted by decree (F167, F168), and impiety could be prosecuted (F169). It did not "
            "seek converts (F151). Animal sacrifice, shared as a meal, is recorded here only (F158, F164). Sources: "
            "Historical Basis section 20.7."
        ),
    },
    "classic_maya": {
        "type": "ethnic",
        "name": "Classic Maya religion",
        "generic": "the Lords' Rites",
        "governments": {"holy_lordship": _b("classic_maya", "F176", "F177")},
        "clergy": {"default": ("ajkuhuun", "Ajk'uhuun", _b("classic_maya", "F177"))},
        "missionary": {},
        "apostle": {},
        "buildingForm": "pyramid_and_plaza",
        "compatibility": {},
        "codex": (
            "Classic Maya kings held sacred office, and courts had ritual specialists such as the ajk'uhuun (F177). "
            "Temple-pyramids, stelae and plazas framed the rites (F178, F180), period endings of the calendar were "
            "celebrated (F181-F184), the ballgame had religious meaning (F179) and ancestors were honoured (F185-F187). It "
            "did not seek converts (F176). Bloodletting and the sacrifice of captives are recorded here only (F180, F183, "
            "F190). The idea of wars timed by Venus is no longer accepted (F188). Sources: Historical Basis section 20.8."
        ),
    },
    "islam": {
        "type": "universalizing",
        "name": "Islam (Ottoman practice)",
        "generic": "the Faith of the Crescent",
        "governments": {"sultanate": _b("islam", "F192", "F229")},
        "clergy": {"default": ("imam", "Imam", _b("islam", "F204", "F207"))},
        "missionary": {"sultanate": ("dervish", "Dervish", _b("islam", "F194"))},
        "apostle": {"sultanate": ("lodge_founder", "Lodge founder", _b("islam", "F212", "F214"))},
        # Phase 5a part 2 (design 8.3): only a war backed by a chief mufti's ruling (F237, F242, F243): the Spiritual
        # council seat must be filled. The Safavid case (a heterodox Muslim rival) cannot be told apart here, as the game
        # has one Islamic tradition, so the target's state religion must differ (D-R41).
        "holyWar": {"sultanate": ("spiritual_seat", _b("islam", "F237", "F242", "F243"))},
        # Phase 5a part 4 (design 23): imams concluded the nikah on the kadi's permission in early Ottoman times (F247) and
        # handled marriage contracts and burials (F207, F208: evidence of the 17th-19th century, a labelled simplification
        # for funerals in the 15th-16th).
        "rites": {"wedding": (_b("islam", "F247", "F207"), {}), "funeral": (_b("islam", "F207", "F208"), {})},
        "scope": "own_and_conquered",
        "buildingForm": "mosque",
        "compatibility": {},
        "codex": (
            "In the Ottoman Empire the imam led prayer in the mosque, which had a mihrab and a minbar; great mosques stood in "
            "complexes funded by pious endowments (waqf) with schools and soup kitchens (F204, F206, F207, F216, F218, F224). "
            "Muslims pray five times a day and gather on Fridays, fast in Ramadan and give alms (F204, F205, F221, F223). "
            "Islam has no ordained clergy (F196). Christians and Jews were protected subjects who paid the cizye, and a "
            "convert stopped paying it (F229, F230); conversion was mostly voluntary, the devşirme being the exception "
            "(F192, F193). The state had no missionary office: dervishes who founded lodges on newly conquered land are the "
            "nearest match, a reading this game labels as such (F194, F212, F214). The sacrifice of Kurban Bayramı is "
            "recorded here only (F245). Sources: Historical Basis section 20.9."
        ),
    },
}

# Display names of the tradition types (design 2.1).
TYPE_NAMES = {"universalizing": "Universalizing", "ethnic": "Ethnic", "mixed": "Mixed"}

# Policies toward other religions (design 6.3: Stability factor k since Phase 1, P since Phase 3, changes since Phase 4b).
POLICY_NAMES = {
    "protected_minority_tax": "Protected minorities pay a tax",
    "toleration": "Toleration",
    "conversion_pressure": "Pressure to convert",
    "conquest_conversion": "Conversion of the conquered",
    "registration_ban": "Registration and a ban",
    "incorporation": "Incorporation of local cults",
}

LANG = {
    "colonynations.religion.none": "None",
    "colonynations.religion.unknown": "Unknown",
    "colonynations.religion.other": "Other faiths",
    "colonynations.command.religion.off": "The Religion module is off (religion.enabled).",
    "colonynations.command.religion.faction": "%1$s: state religion %2$s (%3$s), policy %4$s, share %5$s%%, Stability term %6$s",
    "colonynations.command.religion.town": "  %1$s, %2$s people: %3$s; devotion %4$s",
    "colonynations.command.religion.none": "%1$s has no state religion.",
    "colonynations.command.religion.citizens": "Citizens with a religion record: %1$s",
    "colonynations.command.religion.ran": "Religion day ran: %1$s settlements, %2$s real citizens, %3$s state religions changed.",
    "colonynations.command.religion.set": "%1$s now has the state religion %2$s (set by command; it no longer follows its government).",
    "colonynations.command.religion.unknown_tradition": "No tradition with id %1$s.",
    "colonynations.news.religion.changed": "%1$s has a new state religion: %2$s.",
    # Phase 2a: the temple hut and the clergy job (design 4.1). MineColonies builds these keys from the registry names:
    # BuildingEntry#getTranslationKey "com.<ns>.building.<path>" (+ ".desc" for the hut tooltip, AbstractBlockHut:180),
    # JobEntry "com.<ns>.job.<path>" (tag v1.21.1-1.1.1420).
    "block.colonynations.blockhuttemple": "Temple",
    "com.colonynations.building.cn_temple": "Temple",
    "com.colonynations.building.cn_temple.desc": "The house of worship of the colony's state religion. Its clergy raise devotion; its form follows the tradition (Colony Nations Temples packs).",
    "com.colonynations.job.clergy": "Clergy",
    # Phase 2a part 2: titles (design 4.2) on the faction panel and in the town command.
    "colonynations.panel.clergy": "Clergy: %1$s",
    "colonynations.command.religion.temple": "    Temple level %1$s: %2$s",
    "colonynations.command.religion.temple_empty": "    Temple level %1$s: no clergy yet",
    # Phase 2b part 1: the customs kept today (design section 15).
    "colonynations.command.religion.customs": "  Customs today: %1$s; standing Stability %2$s, Legitimacy %3$s; devotion %4$s",
    "colonynations.command.religion.customs_quiet": "  No custom kept today%1$s; standing Stability %2$s, Legitimacy %3$s; devotion %4$s",
    # Phase 2b part 2: services in real colonies (design section 16).
    "colonynations.command.religion.services": "    Service today from %1$s to %2$s: %3$s%% of adherents attend; happiness factor %4$s, %5$s with relief",
    "colonynations.command.religion.services_none": "    No service today; happiness factor %1$s, %2$s with relief",
    "colonynations.command.religion.attending": "    Now at the service or on the way: %1$s of %2$s adherents",
    # Phase 3: conversions (design section 17).
    "colonynations.command.religion.converts": "    Converts at the last dawn: %1$s",
    "colonynations.command.religion.convert": "%1$s to %2$s %3$s",
    "colonynations.command.religion.services_unhooked": "    No services and no service happiness: MineColonies' citizen AI hook did not load (see the server log)",
    # Phase 4a: missions and congregations (design section 18).
    "colonynations.command.religion.mission_here": "    Mission of %1$s (%2$s) here, %3$s days left",
    "colonynations.command.religion.congregation_here": "    Congregation of %1$s (%2$s) here since day %3$s",
    "colonynations.command.religion.missions": "Missions out: %1$s; congregations standing: %2$s",
    "colonynations.command.religion.mission_line": "  %1$s: %2$s, %3$s, in %4$s (sent from %5$s), %6$s days left",
    "colonynations.command.religion.congregation_line": "  %1$s: %2$s, %3$s, in %4$s since day %5$s",
    "colonynations.command.religion.sent": "%1$s sent a missionary of %2$s to %3$s.",
    "colonynations.command.religion.founded": "%1$s founded a congregation of %2$s in %3$s.",
    "colonynations.news.religion.mission": "%1$s sent a missionary of %2$s to %3$s.",
    "colonynations.news.religion.congregation": "%1$s founded a congregation of %2$s in %3$s.",
    "colonynations.religion.mission.fail.off": "Missions or congregations are off (religion.missions, religion.congregations or religion.conversion).",
    "colonynations.religion.mission.fail.ended": "%1$s no longer exists.",
    "colonynations.religion.mission.fail.no_religion": "%1$s has no state religion.",
    "colonynations.religion.mission.fail.no_row": "%1$s's religion and government send no one for this (design 6.1): missionaries need a documented practice, congregations a universalizing tradition with an apostle.",
    "colonynations.religion.mission.fail.no_slot": "%1$s has no free slot: missionaries come from temples of level 2 or more, apostles from level 4 or more.",
    "colonynations.religion.mission.fail.unknown_target": "%2$s is not a standing settlement of a standing faction.",
    "colonynations.religion.mission.fail.own_town": "%2$s belongs to %1$s: missionaries go to other factions' settlements.",
    "colonynations.religion.mission.fail.scope": "%1$s's missionaries work only in its own settlements and those it occupies (design 6.1).",
    "colonynations.religion.mission.fail.at_war": "%1$s is at war with the holder of %2$s.",
    "colonynations.religion.mission.fail.hostile": "The holder of %2$s is Hostile toward %1$s.",
    "colonynations.religion.mission.fail.banned": "The holder of %2$s bans the religion of %1$s.",
    "colonynations.religion.mission.fail.nothing_to_do": "Nobody in %2$s could convert to the religion of %1$s.",
    "colonynations.religion.mission.fail.influence": "%1$s lacks the Influence.",
    "colonynations.religion.mission.fail.share": "The religion of %1$s has less than 10%% of the people of %2$s.",
    "colonynations.religion.mission.fail.exists": "The religion of %1$s already has a congregation in %2$s.",
    "colonynations.religion.mission.fail.host_religion": "The holder of %2$s already has the religion of %1$s as its state religion.",
    "colonynations.religion.mission.fail.funds": "%1$s lacks the emeralds.",
    "colonynations.institution.effect.temple_exemption": "The clergy of each town's temples are not levied: the town's war strength counts its people less its clergy.",
    # Phase 4b (design 19): conquest, risings, policy changes, the two institutions.
    "colonynations.institution.effect.conquest_conversion": "In a settlement the faction occupies or gained by a peace term, conversion "
                                                            "to its religion is 4x as likely for 100 days, then 2x; for those 100 days "
                                                            "the settlement may rise (0.002 x the share outside the faith a day, "
                                                            "Stability -5) until converts bring that share below 20%.",
    "colonynations.institution.effect.communal_autonomy": "Under the protected minority tax, each protected community of at least "
                                                          "10% of a settlement keeps its own worship: its devotion is held as if half "
                                                          "served by clergy.",
    "colonynations.institution.history.conquest_conversion": "a rising in %1$s against the conversion of the conquered",
    "colonynations.news.religion.rising": "A rising broke out in %1$s against the conversion of the conquered (%2$s%% are outside your "
                                          "faith). Stability -%3$s.",
    "colonynations.command.religion.conquests": "Settlements counted as taken: %1$s",
    "colonynations.command.religion.conquest_occupied": "  %1$s: occupied by %2$s (from %3$s) %4$s days ago; policy %5$s; risings %6$s",
    "colonynations.command.religion.conquest_ceded": "  %1$s: ceded to %2$s by %3$s, taken %4$s days ago; policy %5$s; risings %6$s",
    "colonynations.command.religion.policies": "%1$s holds %2$s. A change costs %3$s Influence and needs %4$s. Allowed:",
    "colonynations.command.religion.policy_line": "  %1$s: %2$s",
    "colonynations.religion.policy_change.decreed": "The leader of %1$s decreed: %2$s.",
    "colonynations.religion.policy_change.adopted": "The council of %1$s adopted %2$s (chance %3$s%%).",
    "colonynations.religion.policy_change.rejected": "The council of %1$s turned down %2$s (chance %3$s%%); half the Influence came back.",
    "colonynations.religion.policy_change.fail.ended": "%1$s no longer exists.",
    "colonynations.religion.policy_change.fail.no_government": "%1$s has no government to put a policy to.",
    "colonynations.religion.policy_change.fail.unknown": "%2$s is not a policy toward other religions.",
    "colonynations.religion.policy_change.fail.not_allowed": "%1$s's government may not hold %2$s (design 6.3).",
    "colonynations.religion.policy_change.fail.already": "%1$s already holds %2$s.",
    "colonynations.religion.policy_change.fail.cooldown": "The council of %1$s turned a change down lately; try again later.",
    "colonynations.religion.policy_change.fail.influence": "%1$s lacks the Influence.",
    # Phase 5a part 1 (design 8 and 20): religion between factions.
    "colonynations.modifier.shared_faith": "Shared faith",
    "colonynations.modifier.religious_friction": "Religious friction",
    "colonynations.modifier.religious_incident": "Religious incident",
    "colonynations.news.religion.incident.mission_refused": "%2$s turned away a missionary of %1$s in %3$s. Opinion -10 both ways.",
    "colonynations.news.religion.incident.congregation_closed": "%2$s closed the congregation of %1$s in %3$s. Opinion -10 both ways.",
    "colonynations.news.religion.incident.festival_dispute": "A festival brought a dispute between the border towns of %1$s and %2$s. "
                                                             "Opinion -10 both ways.",
    "colonynations.command.religion.relations": "Religion between factions: %1$s pairs in friction, %2$s incidents in the last 120 days",
    "colonynations.command.religion.relation_line": "  %1$s and %2$s: friction %3$s; shared faith %4$s, friction opinion %5$s",
    "colonynations.command.religion.incident_line": "  Day %1$s: %2$s, %3$s and %4$s%5$s",
    "colonynations.command.religion.bloc": "%1$s's religious bloc: %2$s (co-religionists at opinion 25 or more, BoP / 100, at most 3)",
    "colonynations.religion.incident.mission_refused": "missionary turned away",
    "colonynations.religion.incident.congregation_closed": "congregation closed",
    "colonynations.religion.incident.festival_dispute": "festival dispute",
    # Phase 5a part 2 (design 8.3, 9.4 and 21): holy war, the player's reform and the Jarldom's conversion.
    "colonynations.religion.holy_war.grounds.incident": "a religious incident between you",
    "colonynations.religion.holy_war.grounds.co_religionists": "co-religionists under their rule",
    "colonynations.news.religion.holy_war.holder": "Your faith sanctions war on %1$s (holy war, on the grounds of %2$s).",
    "colonynations.news.religion.holy_war.target": "%1$s may now wage a holy war on you (on the grounds of %2$s).",
    "colonynations.command.religion.holy_wars": "Holy wars held: %1$s",
    "colonynations.command.religion.holy_war_line": "  %1$s against %2$s, until day %3$s",
    "colonynations.command.religion.reform": "%1$s: state religion %2$s. A change costs %3$s Influence and needs %4$s; then %5$s days of "
                                             "transition (Stability target -20) and Legitimacy -10.",
    "colonynations.command.religion.reform_pending": "%1$s is changing its state religion to %2$s; done on day %3$s.",
    "colonynations.religion.reform.decreed": "The leader of %1$s decreed a change of state religion to %2$s; done in %4$s days.",
    "colonynations.religion.reform.adopted": "The council of %1$s agreed to change the state religion to %2$s (chance %3$s%%); done in "
                                             "%4$s days.",
    "colonynations.religion.reform.rejected": "The council of %1$s turned down a change of state religion to %2$s (chance %3$s%%); half the "
                                              "Influence came back.",
    "colonynations.religion.reform.fail.off": "State-religion reform is off.",
    "colonynations.religion.reform.fail.ended": "%1$s no longer exists.",
    "colonynations.religion.reform.fail.not_player": "%1$s is not a player faction: AI factions change religion only by their own events.",
    "colonynations.religion.reform.fail.no_government": "%1$s has no government to put a reform to.",
    "colonynations.religion.reform.fail.unknown": "%2$s is not a religious tradition.",
    "colonynations.religion.reform.fail.already": "%1$s already holds %2$s.",
    "colonynations.religion.reform.fail.pending": "%1$s is already changing its state religion.",
    "colonynations.religion.reform.fail.cooldown": "The council of %1$s turned a change down lately; try again later.",
    "colonynations.religion.reform.fail.influence": "%1$s lacks the Influence.",
    "colonynations.faction.history.religion": "State religion %1$s: %2$s",
    "colonynations.religion.change.proposed": "change agreed, transition begun",
    "colonynations.religion.change.rejected": "change turned down",
    "colonynations.religion.change.reformed": "now the state religion",
    "colonynations.religion.change.converted": "the ruler converted",
    "colonynations.religion.change.abandoned": "change abandoned",
    # Phase 5a part 3 (design 22): pilgrimages.
    "colonynations.news.religion.pilgrims_out": "Your pilgrims set out (%1$s) for %2$s.",
    "colonynations.news.religion.pilgrims_in": "Pilgrims of %1$s are coming to %2$s.",
    "colonynations.command.religion.pilgrimages": "Pilgrimage centres (providers: %1$s):",
    "colonynations.command.religion.pilgrimage_line": "  %1$s: %2$s (%3$s), weight %4$s; pilgrims from %5$s",
    # Phase 5b part 1 (design 24): the Town Hall's Religion page (core/ReligionViews, ui/WindowReligion).
    "colonynations.rel.tab": "Religion",
    "colonynations.rel.left_title": "Religion",
    "colonynations.rel.menu.overview": "State religion",
    "colonynations.rel.menu.composition": "Composition",
    "colonynations.rel.menu.customs": "Customs",
    "colonynations.rel.menu.clergy": "Temples and clergy",
    "colonynations.rel.menu.policy": "Policy toward other religions",
    "colonynations.rel.menu.reform": "Change of state religion",
    "colonynations.rel.menu.reform_running": "Change of state religion (under way)",
    "colonynations.rel.menu.codex": "Codex",
    "colonynations.rel.none": "Your faction has no state religion.",
    "colonynations.rel.state": "%1$s (%2$s)",
    "colonynations.rel.share_devotion": "Share of your people: %1$s. Devotion: %2$s of 100.",
    "colonynations.rel.policy_now": "Policy toward other religions: %1$s.",
    "colonynations.rel.today": "Kept today: %1$s.",
    "colonynations.rel.today_none": "No custom is kept today.",
    "colonynations.rel.stability": "Stability from religion: %1$s.",
    "colonynations.rel.reform_running": "Changing the state religion to %1$s; done on day %2$s.",
    "colonynations.rel.pilgrimage_to": "Your pilgrims are on the way to %1$s.",
    "colonynations.rel.holy_wars": "Holy wars held or faced: %1$s.",
    "colonynations.rel.town": "%1$s (%2$s people)",
    "colonynations.rel.share_line": "%1$s %2$s: %3$s people, devotion %4$s",
    "colonynations.rel.no_counts": "No holding has been counted yet; counts are taken at dawn.",
    "colonynations.rel.customs_off": "Customs are off (religion.customs).",
    "colonynations.rel.custom_today": "kept today",
    "colonynations.rel.custom_never": "not within the next year",
    "colonynations.rel.custom_in": "in %1$s days",
    "colonynations.rel.no_temple": "This colony has no temple yet. Build one to hire clergy.",
    "colonynations.rel.temple": "Temple, level %1$s",
    "colonynations.rel.no_clergy": "No clergy hired.",
    "colonynations.rel.rite.wedding": "weddings",
    "colonynations.rel.rite.funeral": "funerals",
    "colonynations.rel.rites": "Your clergy lead %1$s.",
    "colonynations.rel.rites_none": "Your clergy lead no weddings or funerals; families keep those rites themselves.",
    "colonynations.rel.missions": "Missions under way",
    "colonynations.rel.mission_line": "To %1$s, until day %2$s",
    "colonynations.rel.no_missions": "No missions under way.",
    "colonynations.rel.congregations": "Your congregations abroad",
    "colonynations.rel.congregation_line": "%1$s: %2$s people",
    "colonynations.rel.policy_cost": "Costs %1$s Influence; %2$s",
    "colonynations.rel.cooldown": "A proposal was turned down lately; you can try again on day %1$s.",
    "colonynations.rel.choose": "Choose",
    "colonynations.rel.reform_cost": "Costs %1$s Influence; %2$s A change takes %3$s days.",
    "colonynations.rel.convert_to": "%1$s (%2$s)",
    "colonynations.rel.propose": "Propose",
    "colonynations.rel.clergy_title": "Clergy: %1$s",
    "colonynations.rel.sources": "Sources: Historical Basis section 20, %1$s (docs/religion/historical-basis.md).",
    # Phase 5b part 2 (design 25): the temple's own window tab (core/TempleViews, ui/WindowTemple).
    "colonynations.temple.tab": "Clergy and congregation",
    "colonynations.temple.no_faction": "This colony belongs to no faction yet, so the temple serves no state religion.",
    "colonynations.temple.header": "Temple of %1$s, level %2$s",
    "colonynations.temple.clergy": "Clergy: %1$s of %2$s places filled",
    "colonynations.temple.unbuilt": "Build the temple to level 1 to hire clergy.",
    "colonynations.temple.congregation": "Congregation",
    "colonynations.temple.adherents": "%1$s people of %2$s live in %3$s; devotion %4$s of 100.",
    "colonynations.temple.capacity": "Its clergy can serve %1$s people (8 + 4 per temple level each).",
    "colonynations.temple.missions": "Missions and congregations",
    "colonynations.temple.no_missionaries": "Your state religion sends no missionaries under your government.",
    "colonynations.temple.mission_slots": "Missions out from this town: %1$s. %3$s places from this temple's level: %2$s.",
    "colonynations.temple.congregations": "Congregations of your faction abroad: %1$s. %3$s places from this temple's level: %2$s.",
    "colonynations.temple.upgrades": "Upgrade path",
    "colonynations.temple.level_line": "Level %1$s: %2$s clergy, serve %3$s people",
    "colonynations.temple.level_places": "; %1$s places %2$s",
}


# Phase 2b: customs (design section 5.3; Rule 9: every custom has benefits and costs). The sizes are the design's game
# numbers. Schedules: "every" = every N days (weekly observance, not scaled); "times" = festivals per year, spread evenly
# over the game year (dates are game placement, not historical dates); "days" = length of each occurrence in real days,
# scaled to the game year (religion.yearDays / 365, at least 1); "offset" = real days from each start (negative: before it,
# so Lent ends as the first holy day begins and the Inca fasts end as the festivals begin); "daily" = kept every day. "hours" = how long attendance
# lasts on an active day (10 = the working day). Phase 5a part 3: the four pilgrimages (kind "pilgrimage") are kept only
# while their tradition has a pilgrimage centre (religion/Pilgrimages); their pilgrims (2% of adherents, "1 in 50") spend
# the working days of the journey at the temple, as the game has no travel to a far centre (design section 22).
# Effects: see design section 15 (happiness, devotion, stability, legitimacy, pause, output, capital_output, food, relief,
# treasury, treasury_per_50, income_share). Kurban, blot and Maya/Inca sacrifice stay codex only (no custom).
CUSTOMS = {
    "mass": ("latin_christianity", "observance", {"every": 7}, 1,
             {"stability": 1, "happiness": 0.05}, {"pause": 0.25}, ("F9", "F10"), "Mass",
             "Mass on Sundays and holy days of obligation, with no unnecessary work."),
    "holy_days": ("latin_christianity", "festival", {"times": 4, "days": 1}, 10,
                  {"happiness": 0.15, "legitimacy": 1}, {"pause": 0.4, "food": 0.10}, ("F9", "F10"), "Holy days",
                  "Holy days of obligation: Mass and rest from unnecessary work (four main feasts here; dates are game placement)."),
    "lent": ("latin_christianity", "fasting", {"times": 1, "days": 40, "offset": -40}, 0,
             {"devotion": 5, "food": -0.15}, {"happiness": -0.05, "output": -0.03}, ("F11",), "Lent",
             "A 40-day period of fasting and abstinence before Easter, Sundays excluded (here it ends as the first holy day begins)."),
    "tithe": ("latin_christianity", "temple_economy", {"daily": True}, 0,
              {"relief": 1}, {"output": -0.02, "income_share": -0.02}, ("F13",), "Tithe",
              "A tenth of income for religious purposes: the clergy, the churches and the poor."),
    "alms": ("latin_christianity", "alms", {"daily": True}, 0,
             {"relief": 1}, {"treasury_per_50": -1}, ("F13", "F29", "F30", "F31"), "Alms",
             "Charity to the poor, in Venice through the scuole, lay confraternities with halls for charitable work."),
    "all_souls": ("latin_christianity", "memorial", {"times": 1, "days": 1}, 1,
                  {"happiness": 0.05}, {"pause": 0.2}, ("F16", "F17"), "All Souls and chantries",
                  "All Souls' Day for all the faithful departed; chantries endowed masses for a founder."),
    "blot": ("norse", "festival", {"times": 4, "days": 1}, 10,
             {"happiness": 0.2, "legitimacy": 1}, {"pause": 0.5, "food": 0.20}, ("F76", "F77"), "Blot feasts",
             "Feasts through the year (four by one count, three in Snorri), led by the godi or the local magnate; all present shared the meal. The rite itself is told in the codex only."),
    "rune_stones": ("norse", "memorial", {"times": 2, "days": 1}, 0,
                    {"legitimacy": 0.5}, {"treasury": -2}, ("F85", "F86"), "Rune stones and mounds",
                    "Stones raised in memory of the dead, mostly powerful people; the wealthiest were buried in mounds."),
    "temple_dues": ("shinbutsu", "temple_economy", {"daily": True}, 0,
                    {"relief": 1, "devotion": 3}, {"income_share": -0.01}, ("F95",), "Temple dues (danka)",
                    "Households owe their temple money and attendance at funerals and ancestral rites."),
    "obon": ("shinbutsu", "festival", {"times": 1, "days": 3}, 10,
             {"happiness": 0.15}, {"pause": 0.4}, ("F95", "F105"), "Obon",
             "The summer festival for the ancestors: graves are cleaned and community dances held."),
    "egyptian_festivals": ("egyptian", "festival", {"times": 3, "days": 1}, 10,
                           {"happiness": 0.15, "legitimacy": 1}, {"pause": 0.4, "food": 0.10}, ("F120", "F121"),
                           "Wag, Sokar and Min festivals", "Festivals named in tomb-chapel lists and held according to the Abusir temple accounts; their rites are not known."),
    "offerings_reversion": ("egyptian", "temple_economy", {"daily": True}, 0,
                            {"relief": 1}, {"food": 0.05}, ("F112",), "Reversion of offerings",
                            "Temple staff are paid daily by the reversion of offerings."),
    "ka_servant": ("egyptian", "memorial", {"daily": True}, 0,
                   {"legitimacy": 0.5}, {"treasury": -1}, ("F115",), "Ka-servants",
                   "Ka-servants keep a dead person's offering cult and manage its property."),
    "inca_festivals": ("inca", "festival", {"times": 2, "days": 1}, 10,
                       {"legitimacy": 2, "happiness": 0.1}, {"pause": 0.4, "food": 0.15}, ("F143",),
                       "Inti Raymi and Capac Raymi", "Inti Raymi in June and Capac Raymi in December."),
    "inca_fasts": ("inca", "fasting", {"times": 2, "days": 3, "offset": -3}, 0,
                   {"devotion": 3}, {"happiness": -0.05}, ("F143", "F144"), "Fasts",
                   "Fasting without salt or chili before the major rites, three days before Inti Raymi."),
    "ceque_shrines": ("inca", "observance", {"every": 7}, 1,
                      {"stability": 1}, {"pause": 0.2}, ("F141", "F142"), "Ceque shrines",
                      "Kin groups keep the shrines on the lines around Cuzco."),
    "greek_festivals": ("greek", "festival", {"times": 2, "days": 1}, 10,
                        {"happiness": 0.2}, {"treasury": -3, "pause": 0.4}, ("F159", "F160", "F161", "F162"),
                        "Panathenaia and Dionysia", "The Panathenaia and the City Dionysia, funded by liturgies such as the choregia."),
    "thesmophoria": ("greek", "fasting", {"times": 1, "days": 1}, 0,
                     {"devotion": 2}, {"output": -0.02}, ("F163", "F164"), "Thesmophoria fast",
                     "The second day of the Thesmophoria, a brief fast kept by women."),
    "period_endings": ("classic_maya", "festival", {"every": 20}, 10,
                       {"legitimacy": 2}, {"treasury": -2, "pause": 0.4}, ("F181", "F182", "F183", "F184"),
                       "Period endings", "Rulers celebrate the ends of the k'atun and its quarters, with the stone-binding rite (compressed to every 20 days)."),
    "ancestor_rites": ("classic_maya", "memorial", {"times": 1, "days": 1}, 1,
                       {"stability": 1}, {"pause": 0.2}, ("F185", "F186", "F187"), "Ancestor rites",
                       "Commemorative rites, such as burning incense, at the ancestors' graves and tombs."),
    "friday_prayer": ("islam", "observance", {"every": 7}, 1,
                      {"stability": 1, "happiness": 0.05}, {"pause": 0.25}, ("F205", "F221"), "Friday prayer",
                      "The Friday noon prayer in the central mosque; Friday is not a day of rest."),
    "ramadan": ("islam", "fasting", {"times": 1, "days": 30}, 0,
                {"devotion": 5, "food": -0.15}, {"output": -0.03, "happiness": -0.05}, ("F204",), "Ramadan",
                "A month of fasting in daylight for healthy adults."),
    "zakat": ("islam", "alms", {"daily": True}, 0,
              {"relief": 1}, {"treasury_per_50": -1}, ("F223",), "Zakat",
              "Obligatory alms, one-fortieth (2.5%) of liquid assets, for the poor and others in need."),
    "waqf": ("islam", "temple_economy", {"daily": True}, 0,
             {"relief": 1, "capital_output": 0.02}, {"income_share": -0.02}, ("F224",), "Waqf",
             "Endowments whose shops, baths and farmland pay for mosques, their staff and public kitchens."),
    "grave_visits": ("islam", "memorial", {"times": 2, "days": 1}, 1,
                     {"happiness": 0.05}, {"pause": 0.1}, ("F228",), "Visiting graves",
                     "Visiting graves, approved as a reminder of death."),
    # Phase 5a part 3 (design 5.3 and 22): pilgrimages, once a year at game placements that miss the festivals. The
    # design's "trade +5%" for Venice and Ise waits for a caravan hook (R-R50).
    "pilgrimage": ("latin_christianity", "pilgrimage", {"times": 1, "days": 2, "offset": 120}, 10,
                   {"devotion": 3}, {"pause": 0.02}, ("F22", "F32"), "Pilgrimage",
                   "Pilgrimage to a great shrine, as to Becket's at Canterbury; Venice was the main port of departure for Jerusalem."),
    "ise_pilgrimage": ("shinbutsu", "pilgrimage", {"times": 1, "days": 3, "offset": 180}, 10,
                       {"devotion": 3}, {"pause": 0.02}, ("F99",), "Ise pilgrimage",
                       "Pilgrimage to Ise, guided by the oshi; confraternities sent members in turn, and pilgrims lived on alms on the road."),
    "eleusis": ("greek", "pilgrimage", {"times": 1, "days": 2, "offset": 90}, 10,
                {"devotion": 4}, {"pause": 0.02}, ("F157", "F165"), "Mysteries at Eleusis",
                "Initiation into the Mysteries at Eleusis, open to free and enslaved who paid the fee and spoke Greek."),
    "hajj": ("islam", "pilgrimage", {"times": 1, "days": 5, "offset": 89}, 10,
             {"devotion": 5, "legitimacy": 1}, {"pause": 0.02, "treasury": -5}, ("F223", "F226", "F227"), "Hajj",
             "The pilgrimage to the holy cities, once in life for those able; the state sent the yearly surre and guarded the caravans."),
}

EFFECTS = ("happiness", "devotion", "stability", "legitimacy", "pause", "output", "capital_output", "food", "relief",
           "treasury", "treasury_per_50", "income_share")

# Phase 2a part 2: how AI towns plan the temple (design section 14; game values, D-R30). Like the library: one per town,
# prestige 1 per level, 6 build points per level, from village tier on. BuildPlanner skips it while Religion is off or
# the government has no state religion; outposts never build it (not on any outpost hut list). The Materializer and
# Construction take its blueprint from Temples.blueprint (the temple packs), not from the style pack by name.
TEMPLE_PROFILE = {
    "type": "cn_temple",
    "blueprint": "cn_temple",
    "prestigePerLevel": 1,
    "buildPoints": 6,
    "minTier": "village",
}


def _role(key, title, basis):
    return {"title": f"colonynations.religion.title.{key}", "basis": basis}


def write(data, lang, write_json):
    for tid, t in TRADITIONS.items():
        body = {
            "type": t["type"],
            "basis": f"basis-religion-{tid}",
            "governments": t["governments"],
            "clergy": {k: _role(*v) for k, v in t["clergy"].items()},
            "missionary": {k: _role(*v) for k, v in t["missionary"].items()},
            "apostle": {k: _role(*v) for k, v in t["apostle"].items()},
            "buildingForm": t["buildingForm"],
            "compatibility": t["compatibility"],
            "name": f"colonynations.religion.{tid}",
            "generic": f"colonynations.religion.{tid}.generic",
            "codex": f"colonynations.codex.religion.{tid}.note",
        }
        if t.get("family"):
            body["family"] = t["family"]
        if t.get("imposed"):
            body["imposed"] = True
        if t.get("scope"):
            body["scope"] = t["scope"]
        if t.get("holyWar"):
            body["holyWar"] = {g: ({"needs": needs, "basis": b} if needs else {"basis": b}) for g, (needs, b) in t["holyWar"].items()}
        if t.get("rites"):
            body["rites"] = {r: ({"basis": b, "except": ex} if ex else {"basis": b}) for r, (b, ex) in t["rites"].items()}
        write_json(os.path.join(data, "traditions", tid + ".json"), body)
        lang[f"colonynations.religion.{tid}"] = t["name"]
        lang[f"colonynations.religion.{tid}.generic"] = t["generic"][0].upper() + t["generic"][1:]
        lang[f"colonynations.codex.religion.{tid}.note"] = t["codex"]
        for group in ("clergy", "missionary", "apostle"):
            for key, title, _basis in t[group].values():
                lang[f"colonynations.religion.title.{key}"] = title
    for k, v in TYPE_NAMES.items():
        lang[f"colonynations.religion.type.{k}"] = v
    for k, v in POLICY_NAMES.items():
        lang[f"colonynations.religion.policy.{k}"] = v
        # Phase 4b: the faction history's policy line (FactionEvent.POLICY with "religion.<id>").
        lang[f"colonynations.policy.religion.{k}"] = f"{v} (toward other religions)"
    write_json(os.path.join(data, "building_profiles", TEMPLE_PROFILE["type"] + ".json"), TEMPLE_PROFILE)
    for cid, (trad, kind, schedule, hours, benefits, costs, sources, name, desc) in CUSTOMS.items():
        assert trad in TRADITIONS and benefits and costs, cid
        assert set(benefits) | set(costs) <= set(EFFECTS), cid
        write_json(os.path.join(data, "customs", cid + ".json"), {
            "tradition": trad, "kind": kind, "schedule": schedule, "hours": hours,
            "benefits": benefits, "costs": costs,
            "basis": _b(trad, *sources),
            "name": f"colonynations.religion.custom.{cid}",
            "desc": f"colonynations.religion.custom.{cid}.desc",
        })
        lang[f"colonynations.religion.custom.{cid}"] = name
        lang[f"colonynations.religion.custom.{cid}.desc"] = desc
    lang.update(LANG)
